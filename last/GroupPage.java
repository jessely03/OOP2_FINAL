import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.HierarchyEvent;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Group page (a JPanel, shown inside MainFrame's CardLayout - no new window).
 */
public class GroupPage extends JPanel implements ServerConnection.Listener {

    private final Navigator navigator;
    private final ChatPanel chatPanel;
    private final ServerConnection connection = ServerConnection.get();

    private final JLabel tripName = new JLabel();
    private final JLabel tripDates = new JLabel();
    private final JLabel memberCount = new JLabel();

    private final JPanel memberList = new JPanel();
    private final JLabel membersTitle = new JLabel();
    private final JLabel inviteCodeLabel = new JLabel();
    private final JLabel userLabel = new JLabel("Not connected");
    private final JTextField joinField = new JTextField();
    private final JLabel joinMessage = new JLabel(" ");

    private TripGroup trip;
    private boolean promptedOnce = false;
    private String lastHost = "localhost";
    private String lastPort = String.valueOf(Protocol.DEFAULT_PORT);

    public GroupPage(Navigator navigator) {
        this.navigator = navigator;
        this.chatPanel = new ChatPanel(navigator);

        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        JPanel top = new JPanel(new BorderLayout());
        top.add(buildHeader(), BorderLayout.NORTH);
        top.add(buildShortcutBar(), BorderLayout.SOUTH);

        add(top, BorderLayout.NORTH);
        add(buildSidebar(), BorderLayout.WEST);
        add(chatPanel, BorderLayout.CENTER);

        setTrip(emptyTrip());
        connection.addListener(this);

        if (navigator instanceof NaviGo app && !app.getSavedUserName().isBlank()) {
            userLabel.setText("Ready as " + app.getSavedUserName());
        }

        // Ask for name + server address the first time this page is actually shown.
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && isShowing() && !promptedOnce) {
                promptedOnce = true;
                SwingUtilities.invokeLater(this::ensureConnected);
            }
        });
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------
    /** Show another trip (called by the server's TRIP message, or by other pages). */
    public void setTrip(TripGroup trip) {
        this.trip = trip;
        tripName.setText(trip.getName());
        tripDates.setText(trip.getDates());
        inviteCodeLabel.setText(trip.getInviteCode());
        refreshMembers();
        chatPanel.setTrip(trip);
    }

    /** Called by NaviGo when the user clicks "Change name" in the main header. */
    public void onUserNameChanged(String newName) {
        if (!connection.isConnected()) {
            userLabel.setText("Ready as " + newName);
            return;
        }
        String currentCode = trip != null ? trip.getInviteCode() : "";
        try {
            closeExistingConnection();
            connection.connect(lastHost, Integer.parseInt(lastPort), newName);
            userLabel.setText("Signed in as " + newName);
            joinMessage.setText(" ");
            if (currentCode != null && !currentCode.isBlank()) {
                connection.send(Protocol.JOIN, currentCode, newName);
            }
        } catch (Exception ex) {
            joinMessage.setText("Could not update name on server: " + ex.getMessage());
        }
    }

    private void closeExistingConnection() {
        for (String methodName : new String[]{"disconnect", "close"}) {
            try {
                Method m = connection.getClass().getMethod(methodName);
                m.invoke(connection);
                return;
            } catch (Exception ignored) {
            }
        }
    }

    private static TripGroup emptyTrip() {
        return new TripGroup("No trip yet", "Join or create a trip", "");
    }

    // ------------------------------------------------------------------
    // Server messages (Observer callbacks, always on the Swing thread)
    // ------------------------------------------------------------------
    @Override
    public void onMessage(String[] f) {
        switch (f[0]) {
            case Protocol.TRIP -> {
                joinField.setText("");
                joinMessage.setText(" ");
                setTrip(new TripGroup(f[1], f[2], f[3]));
            }
            case Protocol.MEMBERS -> {
                trip.getMembers().clear();
                for (int i = 1; i + 2 < f.length; i += 3) {
                    trip.getMembers().add(new Member(f[i], f[i + 1], Boolean.parseBoolean(f[i + 2])));
                }
                refreshMembers();
            }
            case Protocol.MSG -> chatPanel.addMessage(toChatMessage(f));
            case Protocol.ERROR -> joinMessage.setText(f[1]);
            default -> { /* ignore unknown messages */ }
        }
    }

    @Override
    public void onDisconnected() {
        userLabel.setText("Not connected");
        joinMessage.setText("Disconnected from server");
        chatPanel.addMessage(ChatMessage.system("Connection to the server was lost"));
    }

    /** MSG|kind|sender|text|detail|targetPage|time  ->  ChatMessage */
    private ChatMessage toChatMessage(String[] f) {
        ChatMessage.Kind kind = ChatMessage.Kind.valueOf(f[1]);
        String sender = f[2], text = f[3], detail = f[4], target = f[5], time = f[6];
        boolean mine = sender.equals(connection.getUserName());
        return switch (kind) {
            case SYSTEM -> ChatMessage.system(text);
            case TEXT -> ChatMessage.text(sender, mine, text, time);
            default -> ChatMessage.card(kind, sender, mine, text, detail, target, time);
        };
    }

    // ------------------------------------------------------------------
    // Connecting
    // ------------------------------------------------------------------
    /** Returns true when connected (asks the user for name/server if not). */
    private boolean ensureConnected() {
        return connection.isConnected() || showConnectDialog();
    }

    private boolean showConnectDialog() {
        String initialName = connection.getUserName();
        if ((initialName == null || initialName.isBlank()) && navigator instanceof NaviGo app) {
            initialName = app.getSavedUserName();
        }
        JTextField nameField = new JTextField(initialName, 16);
        JTextField hostField = new JTextField(lastHost, 16);
        JTextField portField = new JTextField(lastPort, 6);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 4));
        form.add(new JLabel("Your name"));
        form.add(nameField);
        form.add(new JLabel("Server address (IP of the laptop running ChatServer)"));
        form.add(hostField);
        form.add(new JLabel("Port"));
        form.add(portField);

        while (JOptionPane.showConfirmDialog(this, form, "Connect to NaviGo server",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String user = nameField.getText().trim();
            if (user.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Please enter your name.",
                        "Connect", JOptionPane.ERROR_MESSAGE);
                continue;
            }
            lastHost = hostField.getText().trim();
            lastPort = portField.getText().trim();
            try {
                connection.connect(lastHost, Integer.parseInt(lastPort), user);
                userLabel.setText("Signed in as " + user);
                joinMessage.setText(" ");
                if (navigator instanceof NaviGo app) {
                    app.updateSavedUserName(user);
                }
                return true;
            } catch (NumberFormatException | IOException ex) {
                JOptionPane.showMessageDialog(this, "Could not connect: " + ex.getMessage(),
                        "Connect", JOptionPane.ERROR_MESSAGE);
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Header + shortcut bar
    // ------------------------------------------------------------------
    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout(14, 0));
        header.setBackground(Theme.PRIMARY);
        header.setBorder(new EmptyBorder(14, 16, 14, 20));

        JButton back = new JButton("←");
        back.setFont(Theme.font(Font.BOLD, 20));
        back.setForeground(Theme.WHITE);
        back.setContentAreaFilled(false);
        back.setBorderPainted(false);
        back.setFocusPainted(false);
        back.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        back.setToolTipText("Back to home");
        back.addActionListener(e -> navigator.navigateTo(Navigator.HOME));

        tripName.setFont(Theme.font(Font.BOLD, 20));
        tripName.setForeground(Theme.WHITE);
        tripDates.setFont(Theme.font(Font.PLAIN, 13));
        tripDates.setForeground(Theme.PALE);

        JPanel titles = new JPanel();
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.setOpaque(false);
        titles.add(tripName);
        titles.add(tripDates);

        memberCount.setFont(Theme.font(Font.BOLD, 12));
        memberCount.setForeground(Theme.PRIMARY);
        Theme.RoundedPanel chip = new Theme.RoundedPanel(new BorderLayout(), Theme.WHITE, null, 16);
        chip.setBorder(new EmptyBorder(5, 12, 5, 12));
        chip.add(memberCount);
        JPanel chipWrap = new JPanel(new GridBagLayout());
        chipWrap.setOpaque(false);
        chipWrap.add(chip);

        header.add(back, BorderLayout.WEST);
        header.add(titles, BorderLayout.CENTER);
        header.add(chipWrap, BorderLayout.EAST);
        return header;
    }

    private JComponent buildShortcutBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 10));
        bar.setBackground(Theme.WHITE);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        bar.add(shortcut("Calendar", Navigator.CALENDAR));
        bar.add(shortcut("Itinerary", Navigator.ITINERARY));
        bar.add(shortcut("Map", Navigator.MAP));
        bar.add(shortcut("Split Bill", Navigator.SPLIT_BILL));
        return bar;
    }

    private JComponent shortcut(String label, String page) {
        Theme.RoundedButton b = Theme.outlineButton(label);
        b.addActionListener(e -> navigator.navigateTo(page));
        return b;
    }

    // ------------------------------------------------------------------
    // Sidebar: members, invite code, join, create
    // ------------------------------------------------------------------
    private JComponent buildSidebar() {
        JPanel side = new JPanel(new BorderLayout());
        side.setBackground(Theme.WHITE);
        side.setPreferredSize(new Dimension(230, 0));
        side.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER));

        membersTitle.setFont(Theme.font(Font.BOLD, 14));
        membersTitle.setForeground(Theme.PRIMARY);
        membersTitle.setBorder(new EmptyBorder(16, 16, 8, 16));

        memberList.setLayout(new BoxLayout(memberList, BoxLayout.Y_AXIS));
        memberList.setBackground(Theme.WHITE);
        JPanel listWrap = new JPanel(new BorderLayout());
        listWrap.setBackground(Theme.WHITE);
        listWrap.add(memberList, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(listWrap,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.WHITE);

        side.add(membersTitle, BorderLayout.NORTH);
        side.add(scroll, BorderLayout.CENTER);
        side.add(buildJoinSection(), BorderLayout.SOUTH);
        return side;
    }

    private JComponent buildJoinSection() {
        JPanel box = new JPanel();
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBackground(Theme.WHITE);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                new EmptyBorder(14, 16, 16, 16)));

        // --- who am I ---
        userLabel.setFont(Theme.font(Font.BOLD, 12));
        userLabel.setForeground(Theme.PRIMARY);

        // --- invite code to share ---
        JLabel inviteTitle = smallTitle("Invite code");
        inviteCodeLabel.setFont(Theme.font(Font.BOLD, 15));
        inviteCodeLabel.setForeground(Theme.PRIMARY);
        Theme.RoundedButton copy = Theme.outlineButton("Copy");
        copy.setBorder(new EmptyBorder(5, 12, 5, 12));
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(inviteCodeLabel.getText()), null);
            copy.setText("Copied!");
            Timer t = new Timer(1200, ev -> copy.setText("Copy"));
            t.setRepeats(false);
            t.start();
        });
        Theme.RoundedPanel codeChip = new Theme.RoundedPanel(new BorderLayout(10, 0), Theme.PALE, null, 14);
        codeChip.setBorder(new EmptyBorder(6, 12, 6, 8));
        codeChip.add(inviteCodeLabel, BorderLayout.CENTER);
        codeChip.add(copy, BorderLayout.EAST);

        // --- join another trip ---
        JLabel joinTitle = smallTitle("Join a trip");
        Theme.RoundedPanel field = new Theme.RoundedPanel(new BorderLayout(), Theme.BG, Theme.BORDER, 14);
        field.setBorder(new EmptyBorder(4, 10, 4, 10));
        joinField.setBorder(null);
        joinField.setOpaque(false);
        joinField.setFont(Theme.font(Font.PLAIN, 14));
        joinField.setForeground(Theme.PRIMARY);
        joinField.setCaretColor(Theme.PRIMARY);
        joinField.addActionListener(e -> joinTrip());
        field.add(joinField, BorderLayout.CENTER);

        Theme.RoundedButton join = Theme.primaryButton("Join Trip");
        join.addActionListener(e -> joinTrip());

        Theme.RoundedButton create = Theme.outlineButton("Create a New Trip");
        create.addActionListener(e -> navigator.openCreateTripDialog());

        joinMessage.setFont(Theme.font(Font.PLAIN, 12));
        joinMessage.setForeground(Theme.ERROR);

        for (JComponent c : new JComponent[] { userLabel, inviteTitle, codeChip, joinTitle, field, join, create, joinMessage }) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        codeChip.setMaximumSize(new Dimension(Integer.MAX_VALUE, codeChip.getPreferredSize().height));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, field.getPreferredSize().height + 6));
        join.setMaximumSize(new Dimension(Integer.MAX_VALUE, join.getPreferredSize().height));
        create.setMaximumSize(new Dimension(Integer.MAX_VALUE, create.getPreferredSize().height));

        box.add(userLabel);
        box.add(Box.createVerticalStrut(10));
        box.add(inviteTitle);
        box.add(Box.createVerticalStrut(6));
        box.add(codeChip);
        box.add(Box.createVerticalStrut(16));
        box.add(joinTitle);
        box.add(Box.createVerticalStrut(6));
        box.add(field);
        box.add(Box.createVerticalStrut(8));
        box.add(join);
        box.add(Box.createVerticalStrut(8));
        box.add(create);
        box.add(Box.createVerticalStrut(4));
        box.add(joinMessage);
        return box;
    }

    private JLabel smallTitle(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.BOLD, 12));
        l.setForeground(Theme.TEXT_MUTED);
        return l;
    }

    // ------------------------------------------------------------------
    // Join / create (requests only; the answer arrives as TRIP / ERROR)
    // ------------------------------------------------------------------
    private void joinTrip() {
        String code = joinField.getText().trim();
        if (code.isEmpty()) {
            joinMessage.setText("Please enter an invite code");
            return;
        }
        if (!ensureConnected()) {
            joinMessage.setText("Connect to the server first");
            return;
        }
        joinMessage.setText(" ");
        connection.send(Protocol.JOIN, code, connection.getUserName());
    }

    private void createTrip() {
        if (!ensureConnected()) {
            joinMessage.setText("Connect to the server first");
            return;
        }
        JTextField nameField = new JTextField(18);
        JTextField datesField = new JTextField("Dec 20 - Dec 25", 18);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 4));
        form.add(new JLabel("Trip name"));
        form.add(nameField);
        form.add(new JLabel("Dates (text, e.g. Dec 20 - Dec 25)"));
        form.add(datesField);

        if (JOptionPane.showConfirmDialog(this, form, "Create a trip",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String name = nameField.getText().trim();
            if (name.isEmpty()) {
                joinMessage.setText("Please enter a trip name");
                return;
            }
            joinMessage.setText(" ");
            connection.send(Protocol.CREATE, connection.getUserName(), name, datesField.getText().trim());
        }
    }

    // ------------------------------------------------------------------
    // Member list
    // ------------------------------------------------------------------
    private void refreshMembers() {
        memberList.removeAll();
        for (Member m : trip.getMembers()) {
            memberList.add(buildMemberRow(m));
        }
        int n = trip.getMembers().size();
        membersTitle.setText("Members (" + n + ")");
        memberCount.setText(n + (n == 1 ? " member" : " members"));
        memberList.revalidate();
        memberList.repaint();
    }

    public List<String> getMemberNames() {
    List<String> names = new ArrayList<>();

    if (trip != null) {
        for (Member member : trip.getMembers()) {
            names.add(member.getName());
        }
    }

    return names;
}

    private JComponent buildMemberRow(Member m) {
        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setBackground(Theme.WHITE);
        row.setBorder(new EmptyBorder(6, 16, 6, 16));

        JPanel avatarWrap = new JPanel(new GridBagLayout());
        avatarWrap.setOpaque(false);
        avatarWrap.add(new Theme.Avatar(m.getName(), 34));

        JLabel name = new JLabel(m.getName());
        name.setFont(Theme.font(Font.BOLD, 14));
        name.setForeground(Theme.PRIMARY);
        JLabel role = new JLabel(m.getRole());
        role.setFont(Theme.font(Font.PLAIN, 12));
        role.setForeground(Theme.TEXT_MUTED);
        JPanel texts = new JPanel();
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.setOpaque(false);
        texts.add(name);
        texts.add(role);

        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(m.isOnline() ? Theme.ONLINE : Theme.BORDER);
                g2.fillOval(0, 0, 9, 9);
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(10, 10));
        JPanel dotWrap = new JPanel(new GridBagLayout());
        dotWrap.setOpaque(false);
        dotWrap.add(dot);

        row.add(avatarWrap, BorderLayout.WEST);
        row.add(texts, BorderLayout.CENTER);
        row.add(dotWrap, BorderLayout.EAST);
        return row;
    }
}