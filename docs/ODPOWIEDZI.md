# Odpowiedzi na pytania teoretyczne

## 1. Czym UDP różni się od TCP pod względem połączenia, kolejności, gwarancji dostarczenia i granic wiadomości?

| cecha | TCP | UDP |
|-------|-----|-----|
| połączenie | połączeniowy: nawiązanie (3-way handshake), stan po obu stronach, zamknięcie (FIN/RST) | bezpołączeniowy: każdy datagram jest niezależny, nie ma stanu połączenia |
| kolejność | strumień bajtów dostarczany w kolejności nadania | datagramy mogą przyjść w innej kolejności |
| dostarczenie | gwarantowane (potwierdzenia, retransmisje), bez duplikatów; ewentualnie błąd połączenia | brak gwarancji: datagram może zginąć albo przyjść kilka razy, nadawca się o tym nie dowie |
| granice wiadomości | brak – strumień bajtów, jeden `write` może przyjść w kilku `read` i odwrotnie; aplikacja sama musi wydzielać wiadomości | zachowane – jeden `send` to jeden datagram odebrany w całości jednym `receive` (albo wcale) |

Dodatkowo TCP ma kontrolę przepływu i przeciążenia, a UDP nie – jest prostszy i ma mniejsze
opóźnienia, ale niezawodność (jeśli jest potrzebna) musi zapewnić aplikacja. W tym projekcie
robią to: numery seq, `ACK`, retransmisja po 500 ms i deduplikacja.

## 2. Dlaczego retransmisja bez numeru sekwencyjnego i deduplikacji jest groźna akurat przy SAY?

Retransmisja następuje wtedy, gdy nadawca nie dostał potwierdzenia – ale nie wie, czy zginęło
żądanie, czy tylko potwierdzenie. Jeśli zginęło `ACK`, serwer **już wykonał** `SAY` i rozesłał
wypowiedź. Bez numeru sekwencyjnego serwer nie odróżni retransmisji od nowej wypowiedzi
o tej samej treści, więc wykona ją ponownie – inni gracze zobaczą tę samą linię dwa, trzy razy
(przy duplikatach w sieci nawet bez żadnej retransmisji).

`SAY` jest szczególnie narażone, bo **nie jest idempotentne** i ma skutek uboczny u wielu
odbiorców: każde wykonanie to nowe datagramy `EVENT` do wszystkich graczy w lokacji, których
nie da się „cofnąć”. Dla porównania `LOOK` jest bezpieczny do powtórzenia (tylko odczyt),
a powtórzony `MOVE` co najwyżej się nie powiedzie lub przesunie gracza dalej – również błąd,
ale `SAY` dubluje widoczną treść u wszystkich. Dlatego serwer pamięta ostatni zastosowany seq
i wynik: powtórzony `SAY|n` dostaje ponownie `ACK|n`, ale nie jest wykonywany drugi raz.

## 3. Jak serwer wykrywa, że gracz zniknął, skoro UDP nie ma połączenia?

Nie ma zdarzenia „rozłączenia”, więc serwer wnioskuje o zniknięciu z **ciszy**:

* sesja to adres nadawcy; przy każdym poprawnym datagramie od gracza (komenda, `ACK`, `PING`)
  serwer zapisuje czas ostatniej aktywności;
* klient, nawet gdy użytkownik nic nie robi, wysyła **heartbeat** – `PING` co 5 s (serwer
  odpowiada `PONG`, co z kolei pozwala klientowi wykryć utratę serwera);
* wątek sprzątający serwera cyklicznie sprawdza sesje i usuwa gracza, od którego nic nie
  przyszło przez **15 s** (trzy przegapione heartbeaty – margines na zgubione datagramy),
  a pozostałym graczom w lokacji wysyła `EVENT timeout`.

Gracz, który wychodzi poprawnie, wysyła `LEAVE` – timeout obsługuje przypadki awarii klienta,
zamknięcia okna czy utraty sieci.
