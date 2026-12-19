import java.io.*;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * NaviGo server. Run it once (on one laptop); every friend's NaviGo app connects to it.
 *
 *   javac *.java
 *   java ChatServer          (default port 5000)
 *   java ChatServer 6000     (custom port)
 *
 * DESIGN PATTERNS used here:
 *  - Singleton: TripManager has exactly one instance that owns every trip.
 *  - Observer:  every connected client "subscribes" to its trip (ServerTrip.online);
 *               whenever something happens, ServerTrip.broadcast() notifies all subscribers.
 */
public class ChatServer {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : Protocol.DEFAULT_PORT;
        try (ServerSocket server = new ServerSocket(port)) {
            String ip = "unknown";
            try { ip = InetAddress.getLocalHost().getHostAddress(); } catch (Exception ignored) { }
            System.out.println("NaviGo server running on port " + port);
            System.out.println("Friends on the same Wi-Fi connect to: " + ip + ":" + port);
            System.out.println("Sample invite codes: NAVI-TW25, NAVI-JP26");
            while (true) {
                Socket socket = server.accept();
                Thread t = new Thread(new ClientHandler(socket), "client-" + socket.getRemoteSocketAddress());
                t.setDaemon(true);
                t.start();
            }
        }
    }

    // ------------------------------------------------------------------
    // Singleton: owns every trip
    // ------------------------------------------------------------------
    static final class TripManager {
        private static final TripManager INSTANCE = new TripManager();
        private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

        static TripManager get() { return INSTANCE; }

        private final Map<String, ServerTrip> trips = new HashMap<>();
        private final Random random = new Random();

        private TripManager() {
            // starter trips so you can test join-by-code immediately
            trips.put("NAVI-TW25", new ServerTrip("Taiwan Trip", "Dec 20 - Dec 25", "NAVI-TW25"));
            trips.put("NAVI-JP26", new ServerTrip("Japan Trip", "Mar 3 - Mar 9", "NAVI-JP26"));
        }

        synchronized ServerTrip create(String name, String dates) {
            String code;
            do {
                StringBuilder sb = new StringBuilder("NAVI-");
                for (int i = 0; i < 4; i++) sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
                code = sb.toString();
            } while (trips.containsKey(code));
            ServerTrip trip = new ServerTrip(name, dates, code);
            trips.put(code, trip);
            return trip;
        }

        synchronized ServerTrip find(String code) {
            return trips.get(code);
        }
    }

    // ------------------------------------------------------------------
    // Data model: one shared expense item stored on the server
    // ------------------------------------------------------------------
    static final class ExpenseRecord {
        final String id;
        String name;
        int amount;
        String payer;
        String date;
        String category;
        String participantsCsv;

        ExpenseRecord(String id, String name, int amount, String payer, String date, String category, String participantsCsv) {
            this.id = id;
            this.name = name;
            this.amount = amount;
            this.payer = payer;
            this.date = date;
            this.category = category;
            this.participantsCsv = participantsCsv;
        }
    }

    // ------------------------------------------------------------------
    // One trip: members, chat history, expenses, and connected clients (observers)
    // ------------------------------------------------------------------
    static final class ServerTrip {
        private static final int MAX_HISTORY = 500;

        final String name;
        final String dates;
        final String code;
        private final Map<String, String> roles = new LinkedHashMap<>();      // name -> Host/Member
        private final Map<String, ClientHandler> online = new HashMap<>();     // name -> connection
        private final List<String> history = new ArrayList<>();                // already-encoded MSG lines
        private final List<ExpenseRecord> expenses = new ArrayList<>();        // shared SplitBill items

        ServerTrip(String name, String dates, String code) {
            this.name = name;
            this.dates = dates;
            this.code = code;
        }

        /** Adds a user and sends them the trip + history + bills. Returns an error text, or null on success. */
        synchronized String join(ClientHandler handler, String user, boolean created) {
            if (online.containsKey(user)) {
                return "The name \"" + user + "\" is already online in this trip";
            }
            roles.putIfAbsent(user, roles.isEmpty() ? "Host" : "Member");
            online.put(user, handler);

            handler.send(Protocol.encode(Protocol.TRIP, name, dates, code));
            for (String line : history) handler.send(line);
            handler.send(billsLine());

            post("SYSTEM", "", user + (created ? " created the trip" : " joined the trip"), "", "");
            broadcast(membersLine());
            return null;
        }

        synchronized void leave(String user, ClientHandler handler) {
            if (online.get(user) == handler) {
                online.remove(user);
                broadcast(membersLine());
            }
        }

        /** Stores a message in the history and sends it to everyone in the trip. */
        synchronized void post(String kind, String sender, String text, String detail, String target) {
            String line = Protocol.encode(Protocol.MSG, kind, sender, text, detail, target,
                    LocalTime.now().format(TIME));
            history.add(line);
            if (history.size() > MAX_HISTORY) history.remove(0);
            broadcast(line);
        }

        /** Adds a new expense and broadcasts the updated list to everyone in the trip. */
        synchronized void addExpense(String user, String name, int amount, String payer, String date, String category, String participantsCsv) {
            String id = UUID.randomUUID().toString();
            expenses.add(new ExpenseRecord(id, name, amount, payer, date, category, participantsCsv));
            broadcast(billsLine());
            post("SYSTEM", "", user + " added expense \"" + name + "\" (NT$ " + amount + ")", "", "");
        }

        /** Updates an existing expense by ID and broadcasts the updated list to everyone in the trip. */
        synchronized void editExpense(String user, String id, String name, int amount, String payer, String date, String category, String participantsCsv) {
            for (ExpenseRecord e : expenses) {
                if (e.id.equals(id)) {
                    e.name = name;
                    e.amount = amount;
                    e.payer = payer;
                    e.date = date;
                    e.category = category;
                    e.participantsCsv = participantsCsv;
                    broadcast(billsLine());
                    post("SYSTEM", "", user + " updated expense \"" + name + "\"", "", "");
                    return;
                }
            }
        }

        /** Deletes an existing expense by ID and broadcasts the updated list to everyone in the trip. */
        synchronized void deleteExpense(String user, String id) {
            Iterator<ExpenseRecord> it = expenses.iterator();
            while (it.hasNext()) {
                ExpenseRecord e = it.next();
                if (e.id.equals(id)) {
                    it.remove();
                    broadcast(billsLine());
                    post("SYSTEM", "", user + " deleted expense \"" + e.name + "\"", "", "");
                    return;
                }
            }
        }

        /** Observer pattern: notify every subscribed client. */
        private void broadcast(String line) {
            for (ClientHandler h : online.values()) h.send(line);
        }

        private String membersLine() {
            List<String> fields = new ArrayList<>();
            fields.add(Protocol.MEMBERS);
            for (Map.Entry<String, String> e : roles.entrySet()) {
                fields.add(e.getKey());
                fields.add(e.getValue());
                fields.add(String.valueOf(online.containsKey(e.getKey())));
            }
            return Protocol.encode(fields.toArray(new String[0]));
        }

        private String billsLine() {
            List<String> fields = new ArrayList<>();
            fields.add(Protocol.BILLS);
            fields.add(code);

            for (ExpenseRecord e : expenses) {
                fields.add(e.id);
                fields.add(e.name);
                fields.add(String.valueOf(e.amount));
                fields.add(e.payer);
                fields.add(e.date);
                fields.add(e.category);
                fields.add(e.participantsCsv);
            }

            return Protocol.encode(fields.toArray(new String[0]));
        }
    }

    // ------------------------------------------------------------------
    // One thread per connected client
    // ------------------------------------------------------------------
    static final class ClientHandler implements Runnable {
        private final Socket socket;
        private volatile PrintWriter out;
        private String name;        // only touched by this client's own thread
        private ServerTrip trip;

        ClientHandler(Socket socket) { this.socket = socket; }

        void send(String line) {
            PrintWriter w = out;
            if (w != null) w.println(line);
        }

        @Override public void run() {
            System.out.println("Connected: " + socket.getRemoteSocketAddress());
            try (Socket s = socket;
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))) {
                out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
                String line;
                while ((line = in.readLine()) != null) {
                    try {
                        handle(line);
                    } catch (RuntimeException bad) {
                        error("Bad request");
                    }
                }
            } catch (IOException ignored) {
                // client closed the connection
            } finally {
                if (trip != null) trip.leave(name, this);
                System.out.println("Disconnected: " + socket.getRemoteSocketAddress());
            }
        }

        private void handle(String line) {
            String[] f = Protocol.decode(line);
            switch (f[0]) {
                case Protocol.CREATE -> {
                    if (f.length < 4) { error("Bad request"); return; }
                    String user = f[1].trim(), tripName = f[2].trim(), dates = f[3].trim();
                    if (user.isEmpty() || tripName.isEmpty()) { error("Name and trip name are required"); return; }
                    enter(TripManager.get().create(tripName, dates), user, true);
                }
                case Protocol.JOIN -> {
                    if (f.length < 3) { error("Bad request"); return; }
                    String user = f[2].trim();
                    if (user.isEmpty()) { error("Please enter your name"); return; }
                    ServerTrip found = TripManager.get().find(f[1].trim().toUpperCase());
                    if (found == null) { error("Code not found"); return; }
                    enter(found, user, false);
                }
                case Protocol.CHAT -> {
                    if (trip == null) { error("Join a trip first"); return; }
                    String text = f.length > 1 ? f[1].trim() : "";
                    if (text.isEmpty()) return;
                    if (text.length() > 1000) text = text.substring(0, 1000);
                    trip.post("TEXT", name, text, "", "");
                }
                case Protocol.CARD -> {
                    if (trip == null) { error("Join a trip first"); return; }
                    if (f.length < 5) { error("Bad request"); return; }
                    if (!f[1].equals("ITINERARY_CARD") && !f[1].equals("BILL_CARD")) { error("Bad card"); return; }
                    trip.post(f[1], name, f[2], f[3], f[4]);
                }
                case Protocol.BILL_ADD -> {
                    if (trip == null) { error("Join a trip first"); return; }
                    if (f.length < 7) { error("Bad request"); return; }
                    int amount = Integer.parseInt(f[2]);
                    trip.addExpense(name, f[1], amount, f[3], f[4], f[5], f[6]);
                }
                case Protocol.BILL_EDIT -> {
                    if (trip == null) { error("Join a trip first"); return; }
                    if (f.length < 8) { error("Bad request"); return; }
                    int amount = Integer.parseInt(f[3]);
                    trip.editExpense(name, f[1], f[2], amount, f[4], f[5], f[6], f[7]);
                }
                case Protocol.BILL_DELETE -> {
                    if (trip == null) { error("Join a trip first"); return; }
                    if (f.length < 2) { error("Bad request"); return; }
                    trip.deleteExpense(name, f[1]);
                }
                default -> error("Unknown command");
            }
        }

        private void enter(ServerTrip target, String user, boolean created) {
            if (target == trip) { error("You are already in this trip"); return; }
            String problem = target.join(this, user, created);
            if (problem != null) { error(problem); return; }
            ServerTrip old = trip;
            String oldName = name;
            trip = target;
            name = user;
            if (old != null) old.leave(oldName, this);   // a client is in one trip at a time
        }

        private void error(String text) {
            send(Protocol.encode(Protocol.ERROR, text));
        }
    }
}