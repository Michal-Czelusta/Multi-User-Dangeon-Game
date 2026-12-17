package mud.client;

import mud.common.CommandLine;
import mud.common.LossySocket;
import mud.common.Message;
import mud.common.MessageType;
import mud.common.PacketSocket;
import mud.common.PlainPacketSocket;
import mud.common.ProtocolException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Klient konsolowy: {@code java -jar client.jar <host> <port> <nick> [--drop N] [--dup N]}.
 * Wątek główny czyta komendy z konsoli, a {@link ClientConnection} ma osobne wątki
 * nadawania, odbioru i heartbeatu.
 */
public final class ClientMain {
    private static final String USAGE = "Użycie: java -jar client.jar <host> <port> <nick> [--drop N] [--dup N]";

    private ClientMain() {
    }

    public static void main(String[] args) {
        String host;
        int port;
        String nick;
        int drop;
        int dup;
        try {
            CommandLine cli = CommandLine.parse(args, Set.of("drop", "dup"));
            if (cli.positional().size() != 3) {
                throw new IllegalArgumentException("wymagane są 3 argumenty: host, port i nick");
            }
            host = cli.positional().get(0);
            try {
                port = Integer.parseInt(cli.positional().get(1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("port musi być liczbą");
            }
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("port musi być w zakresie 1..65535");
            }
            nick = cli.positional().get(2);
            drop = cli.intOption("drop", 0, 0, 100);
            dup = cli.intOption("dup", 0, 0, 100);
        } catch (IllegalArgumentException e) {
            System.err.println("Błąd: " + e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }
        System.exit(run(host, port, nick, drop, dup));
    }

    private static int run(String host, int port, String nick, int drop, int dup) {
        ConsoleUi ui = new ConsoleUi(System.out, () -> System.exit(1));
        InetSocketAddress server = new InetSocketAddress(host, port);
        if (server.isUnresolved()) {
            System.err.println("Nie można odnaleźć hosta: " + host);
            return 1;
        }
        PacketSocket socket;
        try {
            socket = new PlainPacketSocket(new DatagramSocket());
        } catch (IOException e) {
            System.err.println("Nie można utworzyć gniazda UDP: " + e.getMessage());
            return 1;
        }
        if (drop > 0 || dup > 0) {
            socket = new LossySocket(socket, drop, dup);
            System.out.println("Tryb strat: drop=" + drop + "%, dup=" + dup + "% (ruch przychodzący i wychodzący)");
        }

        try (ClientConnection connection = new ClientConnection(socket, server, ClientConfig.defaults(), ui)) {
            connection.start();
            System.out.println("Łączenie z " + host + ":" + port + " jako " + nick + "...");
            Message reply;
            try {
                reply = connection.join(nick).get();
            } catch (ExecutionException e) {
                System.err.println(describe(e.getCause()));
                return 1;
            }
            if (reply.type() == MessageType.ERR) {
                System.err.println("Serwer odrzucił dołączenie: " + reply.payload());
                return 1;
            }
            connection.startHeartbeat();
            commandLoop(connection, ui);
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 1;
        }
    }

    private static void commandLoop(ClientConnection connection, ConsoleUi ui) {
        Charset charset = System.console() != null ? System.console().charset() : Charset.defaultCharset();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, charset));
        while (true) {
            ui.prompt();
            String line;
            try {
                line = in.readLine();
            } catch (IOException e) {
                line = null;
            }
            Command command = CommandParser.parse(line);
            switch (command) {
                case Command.Empty empty -> {
                }
                case Command.Help help -> ui.info(CommandParser.HELP);
                case Command.Invalid invalid -> ui.error(invalid.message());
                case Command.Look look -> report(ui, connection.look(), null);
                case Command.Move move -> report(ui, connection.move(move.direction()), null);
                case Command.Say say -> report(ui, connection.say(say.text()), "Ty: " + say.text());
                case Command.Quit quit -> {
                    quit(connection, ui);
                    return;
                }
            }
        }
    }

    /**
     * Wypisuje wynik komendy, gdy nadejdzie (nie blokuje wpisywania kolejnych komend).
     *
     * @param onAck tekst do wypisania po ACK (np. własna linia czatu) albo null
     */
    private static void report(ConsoleUi ui, CompletableFuture<Message> future, String onAck) {
        future.whenComplete((reply, error) -> {
            if (error != null) {
                ui.error(describe(error));
            } else if (reply.type() == MessageType.ERR) {
                ui.error(reply.payload());
            } else if (reply.type() == MessageType.ACK && onAck != null) {
                ui.notify(onAck);
            }
        });
    }

    private static void quit(ClientConnection connection, ConsoleUi ui) {
        try {
            connection.leave().get(5, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            ui.error("Nie potwierdzono wyjścia: " + describe(e.getCause() != null ? e.getCause() : e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        System.out.println("\rDo zobaczenia!");
    }

    private static String describe(Throwable error) {
        if (error instanceof ServerNotRespondingException) {
            return "Serwer nie odpowiada – komenda nie została potwierdzona.";
        }
        if (error instanceof ProtocolException) {
            return "Nie wysłano: " + error.getMessage();
        }
        return "Błąd: " + error.getMessage();
    }
}
