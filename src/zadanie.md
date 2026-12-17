# Zadanie: gra MUD przez UDP (Java 21)

## Cel
Zbuduj wielosobową grę tekstową typu MUD w architekturze klient-serwer, wyłącznie nad UDP (java.net.DatagramSocket). Bez frameworków sieciowych. Dla niezawodności warstwy aplikacyjnej napisz własne seq/ACK/retransmisję/deduplikację.

## Środowisko i ograniczenia
- Java 21, Maven, moduły: `common` (kodek + protokół), `server`, `client`. Testy: JUnit 5.
- Zero zewnętrznych zależności poza JUnit (TUI na końcu jest opcjonalne).
- Kod, komentarze i dokumentacja po polsku, nazwy klas/metod po angielsku.
- Pracuj etapami. Po każdym etapie: uruchom testy, napraw błędy, zrób commit git z sensownym opisem. Nie przechodź dalej na czerwonych testach.
- Nie pytaj mnie o decyzje opisane niżej. Pytaj tylko, jeśli coś jest sprzeczne lub niejasne.

## Decyzje projektowe (przyjmij je)
**Format wiadomości:** tekst UTF-8, `TYP|seq|treść`. Treść jest escapowana (`\\` dla `\`, `\|` dla `|`, `\n` dla nowej linii), żeby `powiedz` mogło zawierać `|` i polskie znaki. Rekord `Message(type, seq, payload)` w module `common`, z metodami `encode()` i `decode()`. Zły datagram (nieznany typ, zły seq, nieprawidłowy UTF-8, za długi) nigdy nie zatrzymuje serwera: odpowiadamy `ERR`.
**Limit:** maksymalnie 1200 bajtów ładunku. Bufory `DatagramPacket` mają co najmniej 1200 B. Za długą wiadomość klient odrzuca przed wysłaniem.
**Typy:** JOIN, WELCOME, LEAVE, MOVE, LOOK, ROOM, SAY, EVENT (powiadomienia o wejściu/wyjściu/ruchu/czacie), PING, PONG, ACK, ERR.
**Sesja:** identyfikacja po `SocketAddress` nadawcy (bez tokenu).
**Seq:** klient numeruje swoje komendy rosnąco od 1. `ACK|n` potwierdza seq=n. Wymagają ACK: JOIN, LEAVE, MOVE, SAY. LOOK, PING i PONG nie wymagają ACK, bo odpowiedź jest potwierdzeniem.
**Retransmisja (klient):** timeout 500 ms, maksymalnie 5 prób, potem błąd „serwer nie odpowiada”.
**Deduplikacja (serwer):** per gracz pamiętaj ostatnio zastosowane seq oraz ostatnie wyniki. Powtórzone seq: nie wykonuj ponownie (SAY nie pojawia się drugi raz), ale ponownie wyślij ACK (i odpowiedź, jeśli była).
**Wiadomości stanu serwera** (ROOM, EVENT, WELCOME) mają własny rosnący numer seq per klient. Klient odrzuca wiadomość stanu starszą niż ostatnio zastosowana (nie cofa świata). Zdecyduj w PROTOKOL.md, czy te wiadomości też mają ACK, i uzasadnij.
**Heartbeat:** klient wysyła PING co 5 s, serwer odpowiada PONG i odświeża czas aktywności. Brak aktywności 15 s: serwer usuwa gracza i powiadamia lokację. Klient bez PONG przez 15 s wypisuje „utracono połączenie z serwerem”.
**Tryb strat:** cienka warstwa `LossySocket` nad `DatagramSocket` z flagami `--drop N` (procent gubionych) i `--dup N` (procent duplikowanych), działa na ruchu przychodzącym i wychodzącym. Dostępna w serwerze i w kliencie. Opisz to w README.md.

## Świat
Mapa 4 lokacji w pliku `world.json` (id, nazwa, krótki opis, wyjścia: polnoc/poludnie/wschod/zachod), wczytywana przy starcie. Zmiana mapy nie wymaga zmian w kodzie sieciowym. Lokacje tworzą sensowny układ (np. siatka 2x2).

## Funkcje serwera
- JOIN z unikalnym nickiem. Duplikat nicku: `ERR` z czytelnym komunikatem. Sukces: WELCOME z opisem lokacji startowej, EVENT do reszty lokacji.
- LEAVE / `wyjdz`: usuwa gracza, EVENT do obecnych w lokacji.
- LOOK (`rozejrzyj`/`look`): opis lokacji, wyjścia, obecni gracze.
- MOVE (`idz <kierunek>`): jeśli wyjście istnieje, przenosi gracza. Gracze w obu lokacjach dostają EVENT, a gracz ROOM z nową lokacją. Błędny kierunek: gracz zostaje, `ERR`.
- SAY (`powiedz`/`say`): dociera tylko do graczy w tej samej lokacji, każdy osobnym datagramem. Nadawca dostaje potwierdzenie (ACK plus własna linia na czacie lub bez, wybierz i opisz w protokole).
- Wątek sprzątający usuwa graczy po 15 s ciszy. Współdzielony stan musi być bezpieczny wątkowo.

## Klient konsolowy
- Osobny wątek odbioru i nadawania (wątki wirtualne Javy 21 są dozwolone).
- Komendy: `/idz <kierunek>`, `/rozejrzyj`, `/powiedz <tekst>`, `/pomoc`, `/wyjdz`. Prefiks `/` zostaje w kliencie, w sieć wychodzi typ wiadomości z PROTOKOL.md.
- Parametry: `java -jar client.jar <host> <port> <nick> [--drop N] [--dup N]`.
- Wypisz czytelnie powiadomienia, nie mieszając ich z wpisywanym tekstem (tyle, ile się da w zwykłej konsoli). TUI (np. Lanterna) tylko jako opcjonalny ostatni etap.

## Etapy (commit po każdym)
1. Szkielet Maven, `common`: rekord `Message`, kodek encode/decode, escapowanie, limit 1200 B. Testy: round-trip, polskie znaki, `|` w treści, za długa wiadomość, śmieciowy datagram.
2. **PROTOKOL.md**: format, UTF-8, limit, tabela typów (kierunek, wymaga ACK, przykład), numeracja seq, timeouty, identyfikacja sesji, deduplikacja, wiadomości stanu, heartbeat. Zaimplementowane zgodnie z dokumentem.
3. Świat: model lokacji, wczytywanie `world.json`, testy.
4. Serwer: pętla odbioru, sesje, JOIN/LEAVE/LOOK/MOVE/SAY, broadcast w lokacji, ERR dla błędnych danych. Testy jednostkowe logiki bez sieci.
5. Niezawodność: klient z retransmisją, dedup na serwerze, odrzucanie przestarzałych wiadomości stanu, `LossySocket` z `--drop`/`--dup`.
6. Heartbeat i timeouty po obu stronach.
7. Klient konsolowy z pełnym zestawem komend.
8. Testy integracyjne na localhost z kilkoma klientami, w tym scenariusze: 30% strat, 20% duplikatów, powtórzony SAY pojawia się raz, duplikat nicku, błędny kierunek, gracz znika po 15 s, ruch widoczny w obu lokacjach.
9. README.md (jak zbudować, uruchomić serwer i klientów, flagi strat i czy dotyczą ruchu wychodzącego, przychodzącego czy obu) oraz odpowiedzi na pytania teoretyczne poniżej.

## Pytania teoretyczne (odpowiedz w `docs/ODPOWIEDZI.md`, zwięźle)
1. Czym UDP różni się od TCP pod względem połączenia, kolejności, gwarancji dostarczenia i granic wiadomości?
2. Dlaczego retransmisja bez numeru sekwencyjnego i deduplikacji jest groźna akurat przy SAY?
3. Jak serwer wykrywa, że gracz zniknął, skoro UDP nie ma połączenia?

## Definicja ukończenia
- `mvn test` przechodzi.
- Serwer i 3 klienci działają jednocześnie na localhost, także z `--drop 30 --dup 20`.
- PROTOKOL.md, README.md i docs/ODPOWIEDZI.md są kompletne i zgodne z kodem.
- Na koniec krótko podsumuj, co zrobiono i jakie założenia przyjęto.