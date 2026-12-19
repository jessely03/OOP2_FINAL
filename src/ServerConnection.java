import javax.swing.SwingUtilities;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The client's single connection to the NaviGo server.
 *
 * DESIGN PATTERNS:
 *  - Singleton: ServerConnection.get() is the one shared connection for the whole app.
 *  - Observer:  pages register a Listener and are called (on the Swing thread) for every
 *               message that arrives from the server.
 */
public final class ServerConnection {

    /** Observer interface. Both methods are always called on the Swing event thread. */
    public interface Listener {
        void onMessage(String[] fields);
        void onDisconnected();
    }

    private static final ServerConnection INSTANCE = new ServerConnection();
    public static ServerConnection get() { return INSTANCE; }

    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Socket socket;
    private volatile PrintWriter out;
    private volatile String userName = "";

    private ServerConnection() {}

    public void addListener(Listener l) { listeners.add(l); }

    public boolean isConnected() {
        Socket s = socket;
        return s != null && !s.isClosed();
    }

    public String getUserName() { return userName; }

    /** Opens the socket. Throws IOException if the server cannot be reached. */
    public synchronized void connect(String host, int port, String user) throws IOException {
        close();
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, port), 4000);
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
        BufferedReader reader = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
        socket = s;
        out = writer;
        userName = user;
        Thread t = new Thread(() -> readLoop(s, reader), "navigo-reader");
        t.setDaemon(true);
        t.start();
    }

    /** Sends one protocol message (see Protocol.java). */
    public void send(String... fields) {
        PrintWriter w = out;
        if (w != null) w.println(Protocol.encode(fields));
    }

    public synchronized void close() {
        Socket old = socket;
        socket = null;   // set first so the reader thread knows this was intentional
        out = null;
        if (old != null) {
            try { old.close(); } catch (IOException ignored) { }
        }
    }

    private void readLoop(Socket s, BufferedReader reader) {
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = Protocol.decode(line);
                SwingUtilities.invokeLater(() -> {
                    for (Listener l : listeners) l.onMessage(fields);
                });
            }
        } catch (IOException ignored) {
            // connection lost
        } finally {
            boolean wasCurrent;
            synchronized (this) {
                wasCurrent = (socket == s);
                if (wasCurrent) { socket = null; out = null; }
            }
            if (wasCurrent) {
                SwingUtilities.invokeLater(() -> {
                    for (Listener l : listeners) l.onDisconnected();
                });
            }
        }
    }
}