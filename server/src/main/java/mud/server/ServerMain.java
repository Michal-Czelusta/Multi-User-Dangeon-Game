package mud.server;

import mud.common.CommandLine;
import mud.common.LossySocket;
import mud.common.PacketSocket;
import mud.common.PlainPacketSocket;
import mud.common.Protocol;
import mud.server.world.World;
import mud.server.world.WorldLoader;

import java.net.DatagramSocket;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Punkt wejścia serwera:
 * {@code java -jar server.jar [--port N] [--world plik.json] [--drop N] [--dup N]}.
 */
public final class ServerMain {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private ServerMain() {
    }

    public static void main(String[] args) {
        CommandLine cli;
        int port;
        int drop;
        int dup;
        try {
            cli = CommandLine.parse(args, Set.of("port", "world", "drop", "dup"));
            port = cli.intOption("port", Protocol.DEFAULT_PORT, 0, 65535);
            drop = cli.intOption("drop", 0, 0, 100);
            dup = cli.intOption("dup", 0, 0, 100);
            if (!cli.positional().isEmpty()) {
                throw new IllegalArgumentException("nieoczekiwany argument: " + cli.positional().get(0));
            }
        } catch (IllegalArgumentException e) {
            System.err.println("Błąd: " + e.getMessage());
            System.err.println("Użycie: java -jar server.jar [--port N] [--world plik.json] [--drop N] [--dup N]");
            System.exit(2);
            return;
        }

        Consumer<String> log = line -> System.out.println("[" + LocalTime.now().format(TIME) + "] " + line);
        try {
            String worldFile = cli.stringOption("world", null);
            World world = worldFile == null ? WorldLoader.loadDefault() : WorldLoader.load(Path.of(worldFile));
            PacketSocket socket = new PlainPacketSocket(new DatagramSocket(port));
            if (drop > 0 || dup > 0) {
                socket = new LossySocket(socket, drop, dup);
            }
            ServerConfig config = ServerConfig.defaults();
            UdpServer server = new UdpServer(new GameLogic(world, config, log), socket, config, log);
            server.start();
            Runtime.getRuntime().addShutdownHook(new Thread(server::close));
            log.accept("Serwer MUD nasłuchuje na porcie UDP " + server.port()
                    + " (lokacji: " + world.rooms().size() + ", straty: drop=" + drop + "%, dup=" + dup + "%)");
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            System.err.println("Nie udało się uruchomić serwera: " + e.getMessage());
            System.exit(1);
        }
    }
}
