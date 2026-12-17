# MUD przez UDP (Java 21)

Wielosobowa gra tekstowa typu MUD w architekturze klient–serwer, działająca wyłącznie nad UDP
(`java.net.DatagramSocket`), bez frameworków sieciowych i bez zależności zewnętrznych
(poza JUnit 5 w testach). Niezawodność (seq, ACK, retransmisja, deduplikacja, heartbeat)
jest zaimplementowana w warstwie aplikacji. Szczegóły protokołu: [PROTOKOL.md](PROTOKOL.md).
Odpowiedzi na pytania teoretyczne: [docs/ODPOWIEDZI.md](docs/ODPOWIEDZI.md).

## Struktura

| moduł    | zawartość |
|----------|-----------|
| `common` | `Message` (kodek `TYP\|seq\|treść`, escapowanie, limit 1200 B), typy, treści `ROOM`/`EVENT`/`WELCOME`, `LossySocket`, stałe protokołu |
| `server` | świat (`world.json`, własny parser JSON), `GameLogic` (logika bez sieci), `UdpServer` (wątek odbioru + wątek sprzątający), `ServerMain` |
| `client` | `ClientConnection` (retransmisja, ACK stanu, heartbeat), parser komend, konsola, `ClientMain`; testy integracyjne |

## Budowanie

Wymagania: JDK 21 lub nowszy, Maven 3.9+.

```
mvn package
```

Powstają wykonywalne pliki `server/target/server.jar` i `client/target/client.jar`
(moduł `common` jest w nie wbudowany). Same testy: `mvn test` (trwają ok. 1 minuty, bo test
usuwania nieaktywnego gracza naprawdę czeka 15 s).

> Jeśli `mvn` nie jest na PATH, można użyć Mavena dołączonego do IntelliJ IDEA
> (`<IntelliJ>/plugins/maven/lib/maven3/bin/mvn.cmd`) i ustawić `JAVA_HOME` na JDK 21+.
> Kod jest kompilowany z `--release 21`, więc działa też na nowszym JDK.

## Uruchomienie

Serwer (domyślnie port 4000, mapa wbudowana w jar):

```
java -jar server/target/server.jar [--port 4000] [--world sciezka/world.json] [--drop N] [--dup N]
```

Klienci (każdy w osobnym terminalu):

```
java -jar client/target/client.jar localhost 4000 Anna
java -jar client/target/client.jar localhost 4000 Bartek
java -jar client/target/client.jar localhost 4000 Celina --drop 30 --dup 20
```

Komendy klienta:

| komenda            | działanie | w sieci |
|--------------------|-----------|---------|
| `/idz <kierunek>`  | przejście: `polnoc`, `poludnie`, `wschod`, `zachod` (także z ogonkami) | `MOVE` |
| `/rozejrzyj`       | opis lokacji, wyjścia, obecni gracze (alias `/look`) | `LOOK` |
| `/powiedz <tekst>` | wypowiedź do graczy w tej samej lokacji (alias `/say`) | `SAY` |
| `/pomoc`           | lista komend (alias `/help`) | – |
| `/wyjdz`           | wyjście z gry (alias `/quit`; także koniec wejścia, Ctrl+Z/Ctrl+D) | `LEAVE` |

Tekst wpisany bez `/` jest wysyłany jak `/powiedz`. Własna wypowiedź pojawia się jako
`Ty: ...` dopiero po potwierdzeniu (ACK) przez serwer.

Gdy komenda mimo 5 prób nie zostanie potwierdzona, klient wypisuje „Serwer nie odpowiada”.
Gdy przez 15 s nie przyjdzie żaden `PONG`, klient wypisuje „utracono połączenie z serwerem”
i kończy działanie. Serwer usuwa gracza po 15 s ciszy i powiadamia jego lokację.

**Polskie znaki w konsoli Windows:** jeśli zamiast ogonków widać krzaki, przełącz konsolę na
UTF-8 (`chcp 65001`) albo uruchom Javę z `-Dstdout.encoding=UTF-8` w terminalu pracującym
w UTF-8 (np. Windows Terminal). Klient czyta wejście w kodowaniu konsoli (`Console.charset()`). Na łączu zawsze jest UTF-8, niezależnie od konsoli.

## Tryb strat (`--drop`, `--dup`)

`LossySocket` to cienka warstwa nad gniazdem UDP, dostępna w serwerze i w kliencie:

* `--drop N` – N% datagramów jest gubionych,
* `--dup N` – N% datagramów jest duplikowanych.

Obie flagi działają **w obu kierunkach** – na ruchu **wychodzącym** (datagram nie zostaje
wysłany albo zostaje wysłany dwa razy) i **przychodzącym** (odebrany datagram jest wyrzucany
albo zwracany z gniazda dwa razy). Flagi podane w kliencie dotyczą więc ruchu tego klienta
w obie strony, a podane w serwerze – całego ruchu serwera w obie strony. Losowanie jest
niezależne dla każdego datagramu; przy uruchomieniu w trybie strat program wypisuje ustawienia.

Przykład „najgorszego przypadku” z zadania:

```
java -jar server/target/server.jar --port 4000
java -jar client/target/client.jar localhost 4000 Anna   --drop 30 --dup 20
java -jar client/target/client.jar localhost 4000 Bartek --drop 30 --dup 20
java -jar client/target/client.jar localhost 4000 Celina --drop 30 --dup 20
```

Wszystkie wypowiedzi i ruchy docierają dokładnie raz i w kolejności; widać jedynie większe
opóźnienia (retransmisja co 500 ms). Przy stratach po obu stronach (np. `--drop 30` także na
serwerze) pojedyncza próba udaje się rzadziej i komenda może czasem zakończyć się komunikatem
„Serwer nie odpowiada” – można ją wtedy powtórzyć.

## Mapa

Plik `server/src/main/resources/world.json` (siatka 2x2):

```
 Brama zamku  ── wschod ──  Dziedziniec
      │                          │
   poludnie                  poludnie
      │                          │
   Kuźnia     ── wschod ──  Wieża strażnicza
```

Własną mapę podaje się opcją `--world`. Format: `{"start": "id", "rooms": [{"id", "name",
"description", "exits": {"polnoc": "id", ...}}]}`. Serwer sprawdza przy starcie, że każde
wyjście prowadzi do istniejącej lokacji. Zmiana mapy nie wymaga zmian w kodzie.

## Testy

`mvn test` uruchamia:

* `common` – kodek (round-trip, polskie znaki, `|` w treści, za długa wiadomość, śmieciowe i losowe
  datagramy, zły UTF-8), treści wielopolowe, `LossySocket` (odsetki strat/duplikatów w obu kierunkach);
* `server` – świat i parser JSON, logika gry bez sieci (JOIN/LEAVE/LOOK/MOVE/SAY, duplikat nicku,
  błędny kierunek, czat tylko w lokacji), deduplikacja i retransmisja stanu, usuwanie po 15 s
  (czas wstrzykiwany), odporność serwera UDP na śmieci;
* `client` – retransmisja (ten sam seq, dokładnie 5 prób), ACK i porządkowanie wiadomości stanu,
  heartbeat, parser komend, oraz **testy integracyjne** z prawdziwym serwerem i kilkoma klientami
  na localhost: 30% strat + 20% duplikatów, powtórzony SAY pojawia się raz, duplikat nicku,
  błędny kierunek, gracz znika po 15 s, ruch widoczny w obu lokacjach.

## Przyjęte założenia

* Limit 1200 B dotyczy całego zakodowanego datagramu (`TYP|seq|treść` w UTF-8).
* Wiadomości stanu (`WELCOME`, `ROOM`, `EVENT`) **mają ACK** i są retransmitowane przez serwer
  aż do potwierdzenia lub usunięcia sesji (uzasadnienie w PROTOKOL.md, p. 5.3).
* Klient wysyła komendy po kolei (stop-and-wait), dlatego serwerowi wystarczy pamiętać ostatni
  seq i ostatni wynik.
* Nadawca `SAY` dostaje tylko `ACK` i sam wypisuje swoją linię.
* Nick: 1–16 liter/cyfr/`_`/`-`, unikalny bez względu na wielkość liter.
* W teście integracyjnym ze stratami klienci mają 10 prób zamiast 5, bo test sprawdza poprawność
  dostarczenia, a nie limit prób (ten sprawdza osobny test); uzasadnienie liczbowe w komentarzu testu.
* TUI (np. Lanterna) pominięto – zadanie oznacza je jako opcjonalne.
