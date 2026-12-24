package at.kartenfieber;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * WLAN-Netzwerk: TCP fuers Spiel, UDP-Broadcast zum Finden.
 * Protokoll: eine Zeile pro Nachricht, Felder durch Tab getrennt.
 */
public class Net {
    public static final int TCP_PORT = 47621;
    public static final int UDP_PORT = 47622;
    static final String MAGIC = "KARTENFIEBER1";
    static final int MAX_PLAYERS = 8;

    /** Was ein Spieler sehen darf. */
    public static class State {
        public boolean running, drew;
        public int myId, currentId;
        public char color = 'R';
        public String top = "--", message = "";
        public final List<String> names = new ArrayList<>();
        public final List<Integer> ids = new ArrayList<>();
        public final List<Integer> counts = new ArrayList<>();
        public final List<String> hand = new ArrayList<>();

        static State of(Game g, int viewer) {
            State s = new State();
            s.running = g.running;
            s.drew = g.drewThisTurn;
            s.myId = viewer;
            s.currentId = g.currentId();
            s.color = g.color;
            s.top = g.top();
            s.message = g.message;
            for (Game.Player p : g.players) {
                s.ids.add(p.id);
                s.names.add(p.name);
                s.counts.add(p.hand.size());
                if (p.id == viewer) s.hand.addAll(p.hand);
            }
            return s;
        }

        String encode() {
            StringBuilder b = new StringBuilder("STATE");
            b.append('\t').append(running ? 1 : 0).append('\t').append(drew ? 1 : 0)
             .append('\t').append(myId).append('\t').append(currentId)
             .append('\t').append(color).append('\t').append(top).append('\t').append(message)
             .append('\t').append(String.join(",", hand));
            for (int i = 0; i < ids.size(); i++) {
                b.append('\t').append(ids.get(i)).append(',').append(counts.get(i)).append(',').append(names.get(i));
            }
            return b.toString();
        }

        static State decode(String[] f) {
            State s = new State();
            s.running = f[1].equals("1");
            s.drew = f[2].equals("1");
            s.myId = Integer.parseInt(f[3]);
            s.currentId = Integer.parseInt(f[4]);
            s.color = f[5].charAt(0);
            s.top = f[6];
            s.message = f[7];
            if (!f[8].isEmpty()) Collections.addAll(s.hand, f[8].split(","));
            for (int i = 9; i < f.length; i++) {
                String[] p = f[i].split(",", 3);
                s.ids.add(Integer.parseInt(p[0]));
                s.counts.add(Integer.parseInt(p[1]));
                s.names.add(p[2]);
            }
            return s;
        }
    }

    public interface Listener {
        void onState(State s);
        void onClosed(String reason);
    }

    /** Gemeinsame Schnittstelle fuer Host und Mitspieler. */
    public interface Session {
        void play(String card, char wish);
        void draw();
        void pass();
        void call();
        void close();
    }

    static String clean(String name) {
        String n = name.replaceAll("[\\t\\r\\n,]", " ").trim();
        if (n.isEmpty()) n = "Spieler";
        return n.length() > 16 ? n.substring(0, 16) : n;
    }

    static boolean isLocal(InetAddress a) {
        byte[] b = a.getAddress();
        boolean uniqueLocalV6 = b.length == 16 && (b[0] & 0xfe) == 0xfc;
        return a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isLoopbackAddress() || uniqueLocalV6;
    }

    /** Eigene WLAN-Adresse(n) fuer die manuelle Eingabe. */
    public static String localAddresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a.getAddress().length == 4 && a.isSiteLocalAddress()) out.add(a.getHostAddress());
                }
            }
        } catch (IOException ignored) {
        }
        return out.isEmpty() ? "unbekannt (WLAN an?)" : String.join(", ", out);
    }

    /** Eine TCP-Verbindung; gesendet wird in einem eigenen Thread. */
    static class Conn {
        final Socket socket;
        private final ExecutorService out = Executors.newSingleThreadExecutor();

        Conn(Socket socket) throws IOException {
            this.socket = socket;
            socket.setSoTimeout(15000);
            socket.setTcpNoDelay(true);
        }

        void send(String line) {
            try {
                out.execute(() -> {
                    try {
                        OutputStream o = socket.getOutputStream();
                        o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                        o.flush();
                    } catch (IOException e) {
                        closeNow();
                    }
                });
            } catch (RejectedExecutionException ignored) {
            }
        }

        BufferedReader reader() throws IOException {
            return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        }

        /** Erst ausstehende Nachrichten senden, dann schliessen. */
        void close() {
            try {
                out.execute(this::closeNow);
            } catch (RejectedExecutionException ignored) {
            }
            out.shutdown();
        }

        void closeNow() {
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    /** Der Host verwaltet das Spiel. Alle Spielzugriffe laufen im Thread "main". */
    public static class Host implements Session {
        private final Game game = new Game();
        private final Map<Integer, Conn> clients = new LinkedHashMap<>();
        private final java.util.concurrent.Executor main;
        private final Listener listener;
        private final ServerSocket server;
        private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
        private final String name;
        private int nextId = 1;
        private volatile boolean closed;

        public Host(String playerName, java.util.concurrent.Executor main, Listener listener) throws IOException {
            this.main = main;
            this.listener = listener;
            this.name = clean(playerName);
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(TCP_PORT));
            game.addPlayer(0, name);
            new Thread(this::accept).start();
            timer.scheduleWithFixedDelay(this::beacon, 0, 1, TimeUnit.SECONDS);
            timer.scheduleWithFixedDelay(() -> main.execute(() -> {
                for (Conn c : clients.values()) c.send("PING");
            }), 3, 3, TimeUnit.SECONDS);
            main.execute(this::publish);
        }

        private void accept() {
            while (!closed) {
                try {
                    Socket s = server.accept();
                    if (!isLocal(s.getInetAddress())) {
                        s.close();
                        continue;
                    }
                    Conn c = new Conn(s);
                    new Thread(() -> serve(c)).start();
                } catch (IOException e) {
                    if (closed) return;
                }
            }
        }

        private void serve(Conn c) {
            int[] id = {-1};
            try {
                BufferedReader in = c.reader();
                String line;
                while ((line = in.readLine()) != null) {
                    String[] f = line.split("\t", -1);
                    main.execute(() -> handle(c, id, f));
                }
            } catch (IOException ignored) {
            }
            main.execute(() -> {
                c.close();
                if (!closed && clients.remove(id[0]) != null) {
                    game.removePlayer(id[0]);
                    publish();
                }
            });
        }

        private void handle(Conn c, int[] id, String[] f) {
            if (closed) return;
            if (f[0].equals("JOIN") && f.length > 1 && id[0] < 0) {
                if (game.running || game.players.size() >= MAX_PLAYERS) {
                    c.send("REJECT\t" + (game.running ? "Die Runde läuft schon" : "Das Spiel ist voll"));
                    c.close();
                    return;
                }
                id[0] = nextId++;
                clients.put(id[0], c);
                game.addPlayer(id[0], clean(f[1]));
                game.message = clean(f[1]) + " ist dabei";
                publish();
                return;
            }
            if (id[0] < 0) return;
            boolean changed = false;
            if (f[0].equals("PLAY") && f.length > 2 && !f[2].isEmpty()) changed = game.play(id[0], f[1], f[2].charAt(0));
            else if (f[0].equals("DRAW")) changed = game.draw(id[0]);
            else if (f[0].equals("PASS")) changed = game.pass(id[0]);
            else if (f[0].equals("CALL")) changed = game.call(id[0]);
            if (changed) publish();
        }

        private void publish() {
            if (closed) return;
            for (Map.Entry<Integer, Conn> e : clients.entrySet()) {
                e.getValue().send(State.of(game, e.getKey()).encode());
            }
            listener.onState(State.of(game, 0));
        }

        private void beacon() {
            try (DatagramSocket s = new DatagramSocket()) {
                s.setBroadcast(true);
                byte[] data = (MAGIC + "\t" + name).getBytes(StandardCharsets.UTF_8);
                List<InetAddress> targets = new ArrayList<>();
                for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!n.isUp() || n.isLoopback()) continue;
                    for (InterfaceAddress a : n.getInterfaceAddresses()) {
                        if (a.getBroadcast() != null && isLocal(a.getAddress())) targets.add(a.getBroadcast());
                    }
                }
                for (InetAddress t : targets) {
                    try {
                        s.send(new DatagramPacket(data, data.length, t, UDP_PORT));
                    } catch (IOException ignored) {
                    }
                }
            } catch (IOException ignored) {
            }
        }

        public void start() { main.execute(() -> { game.start(); publish(); }); }
        @Override public void play(String card, char wish) { main.execute(() -> { if (game.play(0, card, wish)) publish(); }); }
        @Override public void draw() { main.execute(() -> { if (game.draw(0)) publish(); }); }
        @Override public void pass() { main.execute(() -> { if (game.pass(0)) publish(); }); }
        @Override public void call() { main.execute(() -> { if (game.call(0)) publish(); }); }

        @Override public void close() {
            closed = true;
            timer.shutdownNow();
            try { server.close(); } catch (IOException ignored) { }
            main.execute(() -> {
                for (Conn c : clients.values()) c.close();
                clients.clear();
            });
        }
    }

    public static class Client implements Session {
        private volatile Conn conn;
        private volatile boolean closed;
        private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

        public Client(String address, String playerName, java.util.concurrent.Executor main, Listener listener) {
            new Thread(() -> {
                String reason = "Verbindung zum Host verloren";
                try {
                    Socket s = new Socket();
                    InetAddress target = InetAddress.getByName(address);
                    if (!isLocal(target)) throw new IOException("Keine lokale Adresse");
                    s.connect(new InetSocketAddress(target, TCP_PORT), 5000);
                    conn = new Conn(s);
                    if (closed) {
                        conn.close();
                        return;
                    }
                    conn.send("JOIN\t" + clean(playerName));
                    timer.scheduleWithFixedDelay(() -> conn.send("PING"), 3, 3, TimeUnit.SECONDS);
                    BufferedReader in = conn.reader();
                    String line;
                    while ((line = in.readLine()) != null) {
                        String[] f = line.split("\t", -1);
                        if (f[0].equals("STATE")) {
                            State state = State.decode(f);
                            main.execute(() -> { if (!closed) listener.onState(state); });
                        } else if (f[0].equals("REJECT")) {
                            reason = f[1];
                            break;
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    if (conn == null) reason = "Host nicht erreichbar";
                }
                String text = reason;
                main.execute(() -> {
                    if (closed) return;
                    close();
                    listener.onClosed(text);
                });
            }).start();
        }

        private void send(String line) { if (conn != null) conn.send(line); }
        @Override public void play(String card, char wish) { send("PLAY\t" + card + "\t" + wish); }
        @Override public void draw() { send("DRAW"); }
        @Override public void pass() { send("PASS"); }
        @Override public void call() { send("CALL"); }

        @Override public void close() {
            closed = true;
            timer.shutdownNow();
            if (conn != null) conn.close();
        }
    }

    /** Sucht offene Spiele. Meldet (Adresse, Name des Hosts). */
    public static class Finder {
        public interface Found { void found(String address, String name); }
        private DatagramSocket socket;

        public Finder(java.util.concurrent.Executor main, Found callback) {
            try {
                socket = new DatagramSocket(null);
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(UDP_PORT));
            } catch (IOException e) {
                return; // manuelle Eingabe geht weiterhin
            }
            DatagramSocket s = socket;
            new Thread(() -> {
                byte[] buffer = new byte[256];
                while (!s.isClosed()) {
                    try {
                        DatagramPacket p = new DatagramPacket(buffer, buffer.length);
                        s.receive(p);
                        String[] f = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8).split("\t");
                        if (f.length == 2 && f[0].equals(MAGIC)) {
                            String address = p.getAddress().getHostAddress();
                            main.execute(() -> callback.found(address, clean(f[1])));
                        }
                    } catch (IOException ignored) {
                    }
                }
            }).start();
        }

        public void close() { if (socket != null) socket.close(); }
    }
}
