import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * NaviGo wire protocol (shared by client and server).
 *
 * One message = one line of UTF-8 text. Fields are separated by '|'.
 * Every field is URL-encoded first, so text may safely contain '|', newlines, emoji, etc.
 *
 * CLIENT -> SERVER
 *   CREATE|userName|tripName|dates            create a new trip and enter it
 *   JOIN|inviteCode|userName                  enter an existing trip
 *   CHAT|text                                 send a chat message to my current trip
 *   CARD|kind|title|detail|targetPage         share an info card (kind = ITINERARY_CARD or BILL_CARD)
 *   BILL_ADD|name|amount|payer|date|category|participantsCsv          add a synced expense
 *   BILL_EDIT|id|name|amount|payer|date|category|participantsCsv      edit an existing synced expense
 *   BILL_DELETE|id                                                    delete a synced expense
 *
 * SERVER -> CLIENT
 *   TRIP|tripName|dates|inviteCode            "you are now in this trip" (history follows)
 *   MEMBERS|name|role|online|name|role|online...   full member list (triples)
 *   MSG|kind|sender|text|detail|targetPage|time    one chat message (kind = TEXT, ITINERARY_CARD, BILL_CARD, SYSTEM)
 *   BILLS|id|name|amount|payer|date|category|participantsCsv|...   full synced expense list (7 fields per bill)
 *   ERROR|text                                something went wrong
 *
 * DESIGN PATTERN: Factory Method / Utility - encode() and decode() are the single place that
 * builds and parses protocol lines, so no other class formats messages by hand.
 */
public final class Protocol {
    private Protocol() {}

    public static final int DEFAULT_PORT = 5000;

    // client -> server commands
    public static final String CREATE = "CREATE";
    public static final String JOIN = "JOIN";
    public static final String CHAT = "CHAT";
    public static final String CARD = "CARD";
    public static final String BILL_ADD = "BILL_ADD";
    public static final String BILL_EDIT = "BILL_EDIT";
    public static final String BILL_DELETE = "BILL_DELETE";

    // server -> client commands
    public static final String TRIP = "TRIP";
    public static final String MEMBERS = "MEMBERS";
    public static final String MSG = "MSG";
    public static final String BILLS = "BILLS";
    public static final String ERROR = "ERROR";

    public static String encode(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append('|');
            sb.append(URLEncoder.encode(fields[i] == null ? "" : fields[i], StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    public static String[] decode(String line) {
        String[] parts = line.split("\\|", -1);
        for (int i = 0; i < parts.length; i++) {
            parts[i] = URLDecoder.decode(parts[i], StandardCharsets.UTF_8);
        }
        return parts;
    }
}