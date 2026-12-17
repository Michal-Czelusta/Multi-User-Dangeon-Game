# Protokół gry MUD przez UDP

Dokument opisuje protokół aplikacyjny używany między klientem a serwerem. Transport to wyłącznie
UDP (`java.net.DatagramSocket`). Niezawodność (numeracja, potwierdzenia, retransmisja,
deduplikacja) jest zaimplementowana w warstwie aplikacji.

Implementacja: kodek `common/.../Message.java`, typy `MessageType.java`, stałe `Protocol.java`,
treści wielopolowe `KeyValuePayload.java`, `RoomInfo.java`, `WelcomeInfo.java`, `EventInfo.java`.

## 1. Format wiadomości

Jeden datagram = jedna wiadomość:

```
TYP|seq|treść
```

* **Kodowanie:** cały datagram to tekst UTF-8. Odbiorca dekoduje ściśle (błędna sekwencja
  bajtów = błąd, a nie znak zastępczy).
* **TYP:** nazwa z tabeli w punkcie 3, wielkimi literami (`JOIN`, `SAY`, ...).
* **seq:** liczba dziesiętna `>= 0`, maksymalnie 18 cyfr, tylko znaki `0-9`.
* **treść:** dowolny tekst po escapowaniu:

  | znak w treści  | na łączu |
  |----------------|----------|
  | `\`            | `\\`     |
  | `\|`           | `\\|`    |
  | nowa linia     | `\n`     |

  Po dwóch pierwszych separatorach `|` w treści nie może wystąpić nieescapowany `|`,
  a po `\` może wystąpić tylko `\`, `|` lub `n`.
* **Limit:** zakodowany datagram ma maksymalnie **1200 bajtów** (liczone w bajtach UTF-8,
  nie w znakach). Klient odrzuca za długą wiadomość przed wysłaniem. Bufory odbiorcze
  mają 2048 B, żeby wykryć za długi datagram (zamiast go obciąć) i odpowiedzieć `ERR`.
* **Błędne datagramy** (nieznany typ, zły seq, zły UTF-8, za długi, zły escape, brak
  separatorów) nigdy nie zatrzymują serwera: serwer odpowiada `ERR|0|<opis błędu>`
  i obsługuje dalsze datagramy.

### 1.1. Treści wielopolowe

`WELCOME`, `ROOM` i `EVENT` niosą kilka pól. Treść to linie `klucz=wartość` rozdzielone
znakiem nowej linii (który na łączu, po escapowaniu, wygląda jak `\n`). W samych wartościach
`\` jest zapisywany jako `\\`, a nowa linia jako `\n` (escapowanie wewnętrzne, wykonywane przed
escapowaniem całej treści). Listy (wyjścia, gracze) są rozdzielane przecinkami; nick nie może
zawierać przecinka.

| typ      | pola                                                                        |
|----------|-----------------------------------------------------------------------------|
| `ROOM`   | `re` (seq komendy, na którą to odpowiedź, 0 = brak), `id`, `name`, `description`, `exits`, `players` |
| `WELCOME`| jak `ROOM` (z `re=0`) plus `nick`                                            |
| `EVENT`  | `kind`, `player`, opcjonalnie `dir`, opcjonalnie `text`                      |

`players` to inni gracze w lokacji (bez odbiorcy). Rodzaje `kind` w `EVENT`:

| kind      | znaczenie                                                     | dodatkowe pole |
|-----------|---------------------------------------------------------------|----------------|
| `join`    | gracz dołączył do gry w tej lokacji                           | –              |
| `leave`   | gracz wyszedł z gry (`LEAVE`)                                 | –              |
| `timeout` | gracz usunięty po 15 s ciszy                                  | –              |
| `enter`   | gracz wszedł do lokacji                                       | `dir` = strona, z której przyszedł |
| `exit`    | gracz wyszedł z lokacji                                       | `dir` = kierunek, w którym poszedł |
| `say`     | wypowiedź na czacie                                           | `text`         |

### 1.2. Pozostałe treści

* `JOIN`: nick, 1–16 znaków: litery (także polskie), cyfry, `_`, `-`. Nicki są unikalne
  bez względu na wielkość liter (`Anna` i `anna` to ten sam nick).
* `MOVE`: kierunek `polnoc`, `poludnie`, `wschod`, `zachod` (serwer akceptuje też wersję
  z ogonkami i dowolną wielkość liter).
* `SAY`: tekst, niepusty, maksymalnie 1000 B UTF-8 (zapas na pola `EVENT`).
* `ERR`: czytelny komunikat po polsku.
* `LEAVE`, `LOOK`, `PING`, `PONG`, `ACK`: treść pusta.

## 2. Sesja

UDP nie ma połączenia, więc sesją jest **adres nadawcy** (`SocketAddress` = IP + port).
Serwer tworzy sesję po poprawnym `JOIN` z nowego adresu. Każda inna komenda z adresu bez
sesji dostaje `ERR|seq|Nie jesteś w grze...`. Klient używa jednego gniazda przez cały czas
działania, więc jego adres się nie zmienia.

## 3. Typy wiadomości

| typ      | kierunek | wymaga ACK | seq oznacza                 | przykład |
|----------|----------|------------|-----------------------------|----------|
| `JOIN`   | K → S    | tak        | seq komendy klienta         | `JOIN\|1\|Anna` |
| `WELCOME`| S → K    | tak (stan) | seq stanu serwera           | `WELCOME\|1\|re=0\nid=brama\nname=Brama zamku\n...\nnick=Anna` |
| `LEAVE`  | K → S    | tak        | seq komendy klienta         | `LEAVE\|9\|` |
| `MOVE`   | K → S    | tak        | seq komendy klienta         | `MOVE\|3\|wschod` |
| `LOOK`   | K → S    | nie, odpowiedzią jest `ROOM` z `re=seq` | seq komendy klienta | `LOOK\|2\|` |
| `ROOM`   | S → K    | tak (stan) | seq stanu serwera           | `ROOM\|4\|re=3\nid=dziedziniec\nname=Dziedziniec\ndescription=...\nexits=zachod,poludnie\nplayers=Bartek` |
| `SAY`    | K → S    | tak        | seq komendy klienta         | `SAY\|5\|Cześć \\| hej` |
| `EVENT`  | S → K    | tak (stan) | seq stanu serwera           | `EVENT\|6\|kind=say\nplayer=Anna\ntext=Cześć \\| hej` |
| `PING`   | K → S    | nie, odpowiedzią jest `PONG` | seq komendy klienta | `PING\|7\|` |
| `PONG`   | S → K    | nie        | seq odpowiadającego `PING`  | `PONG\|7\|` |
| `ACK`    | K ↔ S    | nie        | seq potwierdzanej wiadomości| `ACK\|3\|` |
| `ERR`    | S → K    | nie        | seq komendy, której dotyczy (0 = nieznana) | `ERR\|3\|Nie ma wyjścia na północ.` |

(W przykładach `\n` to escapowany znak nowej linii, a `\|` w treści – escapowany znak `|`.
W źródle Markdown separatory w tabeli są dodatkowo poprzedzone `\`, żeby nie psuły tabeli.)

`ERR` dla komendy wymagającej ACK zastępuje ACK: komenda została odebrana, ale odrzucona
(duplikat nicku, błędny kierunek, ...). Klient kończy wtedy retransmisję.

## 4. Numeracja seq

Są **dwie niezależne przestrzenie numerów**:

1. **Komendy klienta** (`JOIN`, `LEAVE`, `MOVE`, `LOOK`, `SAY`, `PING`): klient numeruje je
   rosnąco od 1. Klient działa w trybie *stop-and-wait*: w danej chwili w drodze jest co najwyżej
   jedna komenda (`PING` też czeka w tej samej kolejce). Odpowiedzi `ACK`, `ERR`, `PONG`
   (i pole `re` w `ROOM`) niosą seq komendy, której dotyczą.
2. **Wiadomości stanu serwera** (`WELCOME`, `ROOM`, `EVENT`): serwer numeruje je rosnąco
   od 1, osobno dla każdego klienta. Klient potwierdza je `ACK|n`.

## 5. Potwierdzenia i retransmisja

### 5.1. Klient

* Komenda jest wysyłana, a klient czeka **500 ms** na odpowiedź kończącą:
  * `JOIN`, `LEAVE`, `MOVE`, `SAY`: `ACK|seq` albo `ERR|seq`,
  * `LOOK`: `ROOM` z `re=seq` albo `ERR|seq`,
  * `PING`: `PONG|seq`.
* Bez odpowiedzi klient wysyła ten sam datagram ponownie (ten sam seq). Łącznie
  **maksymalnie 5 prób**; potem komenda kończy się błędem „serwer nie odpowiada” i klient
  przechodzi do kolejnej komendy (z kolejnym seq). Nieudany `PING` nie jest zgłaszany
  użytkownikowi – o utracie połączenia decyduje heartbeat (punkt 8).

### 5.2. Serwer – deduplikacja komend

Dla każdej sesji serwer pamięta **ostatnio zastosowany seq** oraz **wynik** (odpowiedzi
natychmiastowe `ACK`/`ERR`/`PONG` wysłane na tę komendę). Ponieważ klient wysyła komendy
po kolei (stop-and-wait), to wystarcza:

| seq przychodzącej komendy | reakcja serwera |
|---------------------------|-----------------|
| `> ostatni`               | wykonaj, zapamiętaj seq i wynik, wyślij odpowiedź |
| `= ostatni` (powtórzenie) | **nie wykonuj ponownie** (np. `SAY` nie pojawi się drugi raz), wyślij ponownie zapamiętany wynik (`ACK`/`ERR`/`PONG`) |
| `< ostatni`               | spóźniony duplikat starej komendy – zignoruj |

Odpowiedzi będące wiadomościami stanu (np. `ROOM` po `MOVE`/`LOOK`) nie są wysyłane
ponownie z pamięci wyniku, bo mają własną niezawodną retransmisję (5.3).

Po `LEAVE` serwer pamięta adres, ostatni seq i wynik jeszcze przez 15 s, żeby powtórzony
`LEAVE` (gdy zginęło `ACK`) dostał ponownie `ACK`, a nie `ERR`.

### 5.3. Wiadomości stanu – decyzja: **mają ACK**

`WELCOME`, `ROOM`, `EVENT` **są potwierdzane** przez klienta (`ACK|n`, n = seq stanu)
i retransmitowane przez serwer co **500 ms aż do potwierdzenia** albo usunięcia sesji
(brak limitu prób – o zerwaniu decyduje 15-sekundowy timeout aktywności).

Uzasadnienie:

* Wiadomości stanu niosą informacje, których klient nie odtworzy sam: czat (`EVENT say`),
  pojawienie się i odejście graczy, nową lokację po ruchu. Przy 30% strat bez ACK
  co trzecia linia czatu i co trzeci ruch innego gracza byłyby niewidoczne.
* Odpowiedź na `LOOK` (`ROOM`) też jest wiadomością stanu: jej retransmisja po stronie
  serwera i retransmisja `LOOK` po stronie klienta działają razem.
* Koszt jest mały: `ACK` to kilka bajtów, a retransmisja dotyczy tylko zgubionych wiadomości.

### 5.4. Klient – odrzucanie przestarzałego stanu

Serwer wysyła wiadomości stanu od razu (wiele może być w drodze), więc mogą przyjść
w innej kolejności lub podwójnie. Klient:

* zawsze odsyła `ACK|n` (także dla duplikatu – poprzedni `ACK` mógł zginąć),
* **odrzuca** wiadomość o seq mniejszym lub równym ostatnio zastosowanemu – świat nigdy
  się nie cofa (np. stary `ROOM` nie nadpisze nowej lokacji),
* wiadomość z „przyszłości” (luka w numeracji) odkłada do bufora i stosuje, gdy dotrą
  brakujące wcześniejsze; dzięki temu powiadomienia wyświetlają się w kolejności nadania
  (bufor obejmuje najwyżej 1024 numery naprzód; dalsze wiadomości są odrzucane bez ACK,
  więc serwer je powtórzy).

Wiadomość kończąca `LOOK` (`ROOM` z `re=seq`) kończy oczekiwanie na odpowiedź już w chwili
odbioru, nawet jeśli czeka jeszcze w buforze na wcześniejsze wiadomości stanu.

## 6. Semantyka komend

| komenda | działanie serwera |
|---------|-------------------|
| `JOIN`  | Nick niepoprawny → `ERR`. Nick zajęty → `ERR` „Nick ... jest już zajęty”. Adres ma już sesję → `ERR`. Sukces: `ACK`, `WELCOME` (lokacja startowa) do gracza, `EVENT join` do innych w lokacji startowej. |
| `LEAVE` | `ACK`, usunięcie gracza, `EVENT leave` do pozostałych w lokacji. |
| `LOOK`  | `ROOM` z `re=seq`: nazwa, opis, wyjścia, obecni gracze. |
| `MOVE`  | Brak wyjścia / nieznany kierunek → `ERR`, gracz zostaje. Sukces: `ACK`, `EVENT exit` do graczy starej lokacji, `EVENT enter` do graczy nowej lokacji, `ROOM` (`re=seq`) z nową lokacją do gracza. |
| `SAY`   | Pusty lub za długi tekst → `ERR`. Sukces: `ACK` do nadawcy, `EVENT say` do każdego innego gracza w tej samej lokacji (każdy osobnym datagramem). **Nadawca nie dostaje `EVENT` ze swoją wypowiedzią** – po `ACK` klient sam wypisuje „Ty: ...”. Dzięki temu nadawca widzi swoją linię dokładnie raz i dopiero wtedy, gdy serwer ją przyjął. |
| `PING`  | `PONG` z tym samym seq, odświeżenie czasu aktywności. |
| `ACK`   | Potwierdzenie wiadomości stanu – usunięcie jej z kolejki retransmisji. |

Serwer ignoruje bez odpowiedzi `ERR`, `PONG` i inne typy, które może wysyłać tylko serwer
(odpowiedź `ERR` na `ERR` mogłaby zapętlić ruch); na pozostałe niedozwolone typy odpowiada `ERR`.

## 7. Timeouty

| parametr                               | wartość |
|----------------------------------------|---------|
| timeout retransmisji (klient i serwer) | 500 ms  |
| maks. liczba prób komendy klienta      | 5       |
| retransmisja stanu przez serwer        | co 500 ms do ACK lub usunięcia sesji |
| interwał `PING`                        | 5 s     |
| brak aktywności → usunięcie gracza     | 15 s    |
| brak `PONG` → „utracono połączenie”    | 15 s    |
| okres pracy wątku sprzątającego        | 100 ms (retransmisje) / sprawdzanie ciszy w każdym cyklu |

## 8. Heartbeat

* Klient wysyła `PING` co 5 s. Serwer odpowiada `PONG` z tym samym seq.
* Serwer odświeża czas aktywności gracza po **każdym** poprawnym datagramie z adresu sesji
  (`PING`, komendy, `ACK`).
* Wątek sprzątający serwera usuwa gracza, który milczy dłużej niż 15 s, i wysyła
  `EVENT timeout` do pozostałych graczy w jego lokacji.
* Klient, który przez 15 s nie dostał żadnego `PONG`, wypisuje
  „utracono połączenie z serwerem” i kończy działanie.

## 9. Przykładowa wymiana

```
K→S  JOIN|1|Anna
S→K  ACK|1|
S→K  WELCOME|1|re=0\nid=brama\nname=Brama zamku\ndescription=...\nexits=wschod,poludnie\nplayers=\nnick=Anna
K→S  ACK|1|                      (potwierdzenie WELCOME, seq stanu 1)
K→S  MOVE|2|wschod
S→K  ACK|2|
S→K  ROOM|2|re=2\nid=dziedziniec\n...
K→S  ACK|2|                      (potwierdzenie ROOM, seq stanu 2)
K→S  SAY|3|Cześć \| hej          (zgubione ACK|3 → klient po 500 ms wysyła SAY|3 ponownie)
S→K  ACK|3|                      (ponownie, bez drugiego EVENT dla innych graczy)
```
