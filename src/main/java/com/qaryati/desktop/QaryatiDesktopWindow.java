package com.qaryati.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.qaryati.desktop.DesktopFields.Field;
import com.qaryati.desktop.DesktopFields.Section;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import static com.qaryati.desktop.DesktopFields.*;
import static com.qaryati.desktop.DesktopWidgets.*;

public final class QaryatiDesktopWindow extends JFrame {
    private static final String VILLAGES = "/villages";
    private static final String CORRECTIONS = "/corrections";
    private static final List<Column> VILLAGE_COLUMNS = List.of(
            column("id", "ID"), column("currentNameEn", "English name"),
            column("currentNameAr", "Arabic name"), column("governorate", "Governorate"),
            column("administrativeAffiliation", "Administrative affiliation"));

    private final DesktopApi api;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JPanel profile = panel(new BorderLayout(8, 8));
    private final JPanel comparison = panel(new BorderLayout(8, 8));
    private final JPanel statistics = panel(new BorderLayout(8, 8));
    private final JPanel corrections = panel(new BorderLayout(8, 8));
    private final JLabel status = plainLabel("Ready");
    private final JLabel accountLabel = plainLabel("Guest");
    private final JButton signButton = button("Sign in", this::toggleAccount);
    private final VillageDirectory directory;
    private DesktopApi.Account account;
    private JsonNode village;
    private int profileRequest;
    private int profileTab;
    private JsonNode firstVillage;
    private JsonNode secondVillage;
    private int comparisonRequest;
    private int correctionRequest;
    private boolean reviewing;

    QaryatiDesktopWindow(DesktopApi api) {
        super("Qaryati — Palestinian Village Archive");
        this.api = api;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1160, 790);
        setMinimumSize(new Dimension(850, 585));
        setLocationRelativeTo(null);

        JPanel root = panel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(12, 18, 10, 18));
        JPanel top = panel(new BorderLayout());
        JPanel name = panel(new BorderLayout());
        name.add(heading("Qaryati", 31), BorderLayout.NORTH);
        name.add(new JLabel("Palestinian Village Archive"), BorderLayout.SOUTH);
        top.add(name, BorderLayout.WEST);
        top.add(actions(accountLabel, signButton), BorderLayout.EAST);
        root.add(top, BorderLayout.NORTH);

        directory = new VillageDirectory("Open village", row -> openVillage(row.path("id").asLong(), 0), true);
        tabs.addTab("Village directory", directory);
        tabs.addTab("Village profile", profile);
        tabs.addTab("Population comparison", comparison);
        tabs.addTab("Corrections", corrections);
        tabs.addTab("Statistics", statistics);
        tabs.addChangeListener(event -> {
            if (tabs.getSelectedComponent() == statistics) loadStatistics();
            if (tabs.getSelectedComponent() == corrections) showCorrections();
        });
        root.add(tabs, BorderLayout.CENTER);
        root.add(status, BorderLayout.SOUTH);
        setContentPane(root);
        showProfile();
        showComparison();
        showCorrections();
        directory.load(0);
    }

    private boolean isAdmin() {
        return account != null && account.isAdmin();
    }

    private void toggleAccount() {
        if (account != null) {
            updateAccount(null);
            status.setText("Signed out.");
            return;
        }
        edit("Sign in to Qaryati", "Sign in",
                List.of(required("username", "Username"), password("password", "Password")), NullNode.getInstance(), "",
                data -> api.send("POST", "/auth/login", data, null), result -> {
                    updateAccount(new DesktopApi.Account(value(result, "username"), value(result, "token"), value(result, "role")));
                    status.setText("Signed in.");
                });
    }

    private void updateAccount(DesktopApi.Account next) {
        account = next;
        signButton.setText(next == null ? "Sign in" : "Sign out");
        accountLabel.setText(next == null ? "Guest" : next.username() + (next.isAdmin() ? " · Administrator" : ""));
        directory.add.setVisible(next != null);
        reviewing = false;
        showProfile();
        showCorrections();
    }

    private void openVillage(long id, int subtab) {
        tabs.setSelectedComponent(profile);
        int request = ++profileRequest;
        refresh(profile, new JLabel("Loading village…", SwingConstants.CENTER));
        fetch(() -> api.get(VILLAGES + "/" + id, null), result -> {
            if (request == profileRequest) {
                village = result;
                profileTab = subtab;
                showProfile();
            }
        });
    }

    private void editVillage(JsonNode existing) {
        boolean newVillage = existing == null;
        String path = newVillage ? VILLAGES : VILLAGES + "/" + value(existing, "id");
        DesktopApi.Account author = account;
        edit(newVillage ? "Add village" : "Edit village", "Save village", VILLAGE,
                newVillage ? NullNode.getInstance() : existing, "",
                data -> api.send(newVillage ? "POST" : "PUT", path, data, author), saved -> {
                    directory.load(0);
                    openVillage(saved.path("id").asLong(), newVillage ? 0 : profileTab);
                });
    }

    private void showProfile() {
        if (village == null) {
            refresh(profile, new JLabel("Choose a village from the directory.", SwingConstants.CENTER));
            return;
        }
        JsonNode selected = village;
        long id = selected.path("id").asLong();
        JPanel content = panel(new BorderLayout(4, 8));
        JPanel title = panel(new BorderLayout());
        title.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
        title.add(heading(villageName(selected), 31), BorderLayout.NORTH);
        title.add(plainLabel(value(selected, "governorate")), BorderLayout.SOUTH);
        JPanel top = panel(new BorderLayout());
        top.add(title, BorderLayout.CENTER);
        JPanel controls = actions(button("Compare population", () -> {
            firstVillage = selected;
            if (secondVillage != null && secondVillage.path("id").asLong() == id) secondVillage = null;
            showComparison();
            tabs.setSelectedComponent(comparison);
        }));
        if (account != null) controls.add(button("Edit village", () -> editVillage(selected)));
        if (isAdmin()) controls.add(button("Delete village", () ->
                delete(VILLAGES + "/" + id, "Delete this village and its related records?", () -> {
                    village = null;
                    showProfile();
                    tabs.setSelectedComponent(directory);
                    directory.load(0);
                })));
        top.add(controls, BorderLayout.EAST);
        content.add(top, BorderLayout.NORTH);

        JTabbedPane sections = new JTabbedPane();
        sections.addTab("Overview", panel(new BorderLayout()));
        SECTIONS.forEach(section -> sections.addTab(section.name(), panel(new BorderLayout(0, 5))));
        sections.addTab("Nearby villages", panel(new BorderLayout(0, 5)));
        sections.setSelectedIndex(profileTab);
        Runnable load = () -> {
            profileTab = sections.getSelectedIndex();
            JPanel body = (JPanel) sections.getSelectedComponent();
            body.removeAll();
            if (profileTab == 0) overview(body, selected, id);
            else if (profileTab == SECTIONS.size() + 1) nearby(body, id);
            else showRecords(body, id, SECTIONS.get(profileTab - 1));
            body.revalidate();
            body.repaint();
        };
        sections.addChangeListener(event -> load.run());
        content.add(sections, BorderLayout.CENTER);
        refresh(profile, content);
        load.run();
    }

    private void overview(JPanel body, JsonNode selected, long id) {
        String details = describe(selected, VILLAGE);
        JPanel columns = panel(new GridLayout(1, 2, 12, 0));
        columns.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        columns.add(textBox(details));
        JPanel analytics = panel(new BorderLayout());
        analytics.add(new JLabel("Loading archive summary…", SwingConstants.CENTER));
        columns.add(analytics);
        body.add(columns);
        fetch(() -> api.get(VILLAGES + "/" + id + "/analytics", null), result -> {
            String summary = describe(result, List.of(text("latestPopulation", "Latest recorded population"),
                    text("latestPopulationYear", "Reference year"), text("historicalNamesCount", "Historical names"),
                    text("historicalEventsCount", "Historical events"), text("landmarksCount", "Landmarks"),
                    text("economyItemsCount", "Economic activities"), text("publicFacilitiesCount", "Public facilities")));
            refresh(analytics, textBox(summary));
        });
    }

    private void nearby(JPanel body, long id) {
        Rows rows = new Rows(List.of(new Column("Village", DesktopWidgets::villageName),
                column("governorate", "Governorate"), column("distanceKm", "Distance (km)")), "Nearby villages");
        JTextField radius = new JTextField("15", 5);
        JLabel label = labelFor("Radius (km)", radius);
        Runnable load = () -> {
            String distance = radius.getText().strip();
            try {
                double number = Double.parseDouble(distance);
                if (number <= 0 || !Double.isFinite(number)) throw new NumberFormatException();
            } catch (NumberFormatException ex) {
                status.setText("Enter a positive radius in kilometres.");
                return;
            }
            fetch(() -> api.get(VILLAGES + "/" + id + "/nearby?radiusKm=" + DesktopApi.encode(distance), null), rows::setRows);
        };
        body.add(actions(label, radius, button("Search nearby", load), button("Open selected", () ->
                withSelection(rows, row -> openVillage(row.path("villageId").asLong(), 0)))), BorderLayout.NORTH);
        radius.addActionListener(event -> load.run());
        body.add(rows.scrolling(), BorderLayout.CENTER);
        load.run();
    }

    private void showRecords(JPanel body, long villageId, Section section) {
        String path = "/" + section.path();
        Rows rows = new Rows(section.fields().stream().map(field -> column(field.key(), field.label())).toList(), section.name());
        Runnable load = () -> fetch(() -> api.get(path + "/village/" + villageId, null), rows::setRows);
        JPanel controls = actions(button("View selected", () -> withSelection(rows, row ->
                showText(section.name(), describe(row, section.fields())))));
        if (account != null) {
            controls.add(button("Add " + section.record(), () -> editRecord(section, villageId, null, load)));
            if (section.supportsEdit() && (section.correctionType() == null || isAdmin())) {
                controls.add(button("Edit selected", () -> withSelection(rows, row ->
                        editRecord(section, villageId, row, load))));
            }
        }
        if (section.correctionType() != null) {
            controls.add(button("Suggest a correction", () -> withSelection(rows, row -> {
                if (account == null) toggleAccount();
                else suggest(section, row);
            })));
        }
        if (isAdmin()) {
            controls.add(button("Delete selected", () -> withSelection(rows, row ->
                    delete(path + "/" + value(row, "id"), "Delete this " + section.record() + "?", load))));
        }
        body.add(controls, BorderLayout.NORTH);
        body.add(rows.scrolling(), BorderLayout.CENTER);
        load.run();
    }

    private void editRecord(Section section, long villageId, JsonNode existing, Runnable saved) {
        boolean adding = existing == null;
        String path = "/" + section.path() + (adding ? "" : "/" + value(existing, "id"));
        DesktopApi.Account author = account;
        edit((adding ? "Add " : "Edit ") + section.record(), "Save record", section.fields(),
                adding ? NullNode.getInstance() : existing, "", data -> {
                    data.put("villageId", villageId);
                    return api.send(adding ? "POST" : "PUT", path, data, author);
                }, ignored -> saved.run());
    }

    private void suggest(Section section, JsonNode record) {
        boolean event = "EVENT_YEAR".equals(section.correctionType());
        String field = event ? "event year" : "population count";
        String current = value(record, section.correctionKey());
        DesktopApi.Account author = account;
        edit("Suggest a correction", "Submit correction",
                List.of(number("proposedValue", "Proposed " + field, true), required("evidenceUrl", "Source URL")),
                NullNode.getInstance(), "Current " + field + ": " + (current.isEmpty() ? "No recorded value" : current),
                data -> {
                    data.put("field", section.correctionType());
                    data.put("targetId", record.path("id").asLong());
                    return api.send("POST", CORRECTIONS, data, author);
                }, ignored -> {
                    reviewing = false;
                    if (tabs.getSelectedComponent() == corrections) showCorrections();
                    else tabs.setSelectedComponent(corrections);
                    status.setText("Correction submitted for review.");
                });
    }

    private void showComparison() {
        JPanel box = panel(new BorderLayout(6, 8));
        box.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JPanel choices = panel(new GridLayout(1, 2, 8, 0));
        choices.add(villageChoice("First village", firstVillage, row -> firstVillage = row));
        choices.add(villageChoice("Second village", secondVillage, row -> secondVillage = row));
        JPanel controls = panel(new BorderLayout(8, 0));
        controls.add(choices);
        JButton compare = button("Compare villages", () -> compare(box));
        compare.setEnabled(firstVillage != null && secondVillage != null);
        controls.add(compare, BorderLayout.EAST);
        box.add(controls, BorderLayout.NORTH);
        box.add(new JLabel("Choose two villages to compare their recorded population.", SwingConstants.CENTER));
        comparisonRequest++;
        refresh(comparison, box);
    }

    private JPanel villageChoice(String label, JsonNode selection, Consumer<JsonNode> picked) {
        JPanel field = actions(new JLabel(label), button(selection == null ? "Choose village…" : villageName(selection), () -> {
            JDialog dialog = new JDialog(this, "Choose " + label.toLowerCase(java.util.Locale.ENGLISH), true);
            VillageDirectory picker = new VillageDirectory("Choose selected", row -> {
                picked.accept(row);
                dialog.dispose();
                showComparison();
            }, false);
            dialog.setContentPane(picker);
            dialog.setSize(840, 510);
            dialog.setLocationRelativeTo(this);
            dialog.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            picker.load(0);
            dialog.setVisible(true);
        }));
        return field;
    }

    private void compare(JPanel box) {
        long first = firstVillage.path("id").asLong();
        long second = secondVillage.path("id").asLong();
        if (first == second) {
            status.setText("Choose two different villages.");
            return;
        }
        int request = ++comparisonRequest;
        fetch(() -> api.get(VILLAGES + "/population-comparison?firstVillageId=" + first
                + "&secondVillageId=" + second, null), result -> {
            if (request != comparisonRequest) return;
            BorderLayout layout = (BorderLayout) box.getLayout();
            box.remove(layout.getLayoutComponent(BorderLayout.CENTER));
            box.add(comparisonResult(result), BorderLayout.CENTER);
            box.revalidate();
            box.repaint();
        });
    }

    private JComponent comparisonResult(JsonNode result) {
        JsonNode years = result.path("years");
        if (years.isEmpty()) return new JLabel("Neither village has a recorded population.", SwingConstants.CENTER);
        String first = villageName(result.path("first"));
        String second = villageName(result.path("second"));
        JPanel resultPanel = panel(new BorderLayout(6, 8));
        JLabel firstKey = new JLabel("■ " + first);
        firstKey.setForeground(OLIVE);
        JLabel secondKey = new JLabel("■ " + second);
        secondKey.setForeground(RUST);
        JsonNode growth = result.path("growth");
        String caption = growth.isObject()
                ? value(growth, "fromYear") + "–" + value(growth, "toYear") + " · "
                    + first + ": " + change(growth.path("first")) + "  ·  " + second + ": " + change(growth.path("second"))
                : "Growth requires at least two years with records for both villages.";
        JPanel chartPanel = panel(new BorderLayout());
        chartPanel.add(actions(firstKey, secondKey), BorderLayout.NORTH);
        JScrollPane chart = new JScrollPane(new PopulationChart(years, first, second));
        chart.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        chartPanel.add(chart, BorderLayout.CENTER);
        chartPanel.add(actions(new JLabel(caption)), BorderLayout.SOUTH);
        resultPanel.add(chartPanel, BorderLayout.NORTH);

        Rows rows = new Rows(List.of(column("year", "Year"),
                new Column(first + " · population", row -> reading(row, "first", "population", "No record")),
                new Column(first + " · source", row -> reading(row, "first", "source", "")),
                new Column(second + " · population", row -> reading(row, "second", "population", "No record")),
                new Column(second + " · source", row -> reading(row, "second", "source", ""))), "Population records and sources");
        rows.setRows(years);
        resultPanel.add(rows.scrolling(), BorderLayout.CENTER);
        resultPanel.add(actions(button("View selected sources", () -> withSelection(rows, row ->
                showText("Sources for " + value(row, "year"),
                        first + "\n" + reading(row, "first", "source", "No record") + "\n\n"
                                + second + "\n" + reading(row, "second", "source", "No record"))))), BorderLayout.SOUTH);
        return resultPanel;
    }

    private String reading(JsonNode row, String village, String key, String missing) {
        return row.path(village).path(key).asText(missing);
    }

    private String change(JsonNode change) {
        long amount = change.path("populationChange").asLong();
        String percent = value(change, "percentChange");
        return (amount > 0 ? "+" : "") + amount + (percent.isBlank()
                ? " (percentage unavailable from zero)" : " (" + percent + "%)");
    }

    private void showCorrections() {
        int render = ++correctionRequest;
        if (account == null) {
            refresh(corrections, actions(new JLabel("Sign in to view or review corrections."),
                    button("Sign in", this::toggleAccount)));
            return;
        }
        DesktopApi.Account viewer = account;
        JPanel box = panel(new BorderLayout(6, 8));
        box.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JComboBox<String> filter = new JComboBox<>(new String[] {"PENDING", "APPROVED", "REJECTED", "All decisions"});
        JPanel top = actions(new JLabel(reviewing ? "Administrator review queue" : "My submissions"));
        if (viewer.isAdmin()) {
            top.add(button(reviewing ? "My submissions" : "Review queue", () -> {
                reviewing = !reviewing;
                showCorrections();
            }));
        }
        if (reviewing) {
            top.add(labelFor("Status", filter));
            top.add(filter);
        }
        box.add(top, BorderLayout.NORTH);
        Rows rows = new Rows(List.of(column("id", "ID"), column("targetLabel", "Record"),
                new Column("Field", QaryatiDesktopWindow::correctionField),
                column("previousValue", "Original"), column("proposedValue", "Proposed"),
                column("status", "Status"), column("reviewedBy", "Reviewed by")), "Corrections");
        box.add(rows.scrolling(), BorderLayout.CENTER);
        JPanel footer = actions(button("View selected", () -> withSelection(rows, row -> showText(
                "Correction details", describeCorrection(row)))));
        if (reviewing) {
            footer.add(button("Approve", () -> withSelection(rows, row -> decide(row, true, () -> showCorrections()))));
            footer.add(button("Reject", () -> withSelection(rows, row -> decide(row, false, () -> showCorrections()))));
        }
        PageControls pages = new PageControls();
        footer.add(pages.controls);
        box.add(footer, BorderLayout.SOUTH);
        boolean adminQueue = reviewing;
        Consumer<Integer> load = page -> {
            int sequence = ++pages.request;
            String state = adminQueue && filter.getSelectedIndex() != 3 ? "&status=" + filter.getSelectedItem() : "";
            String path = CORRECTIONS + (adminQueue ? "/review" : "/mine") + "?page=" + page + state;
            fetch(() -> api.get(path, viewer), result -> {
                if (render == correctionRequest && sequence == pages.request) {
                    rows.setRows(result.path("content"));
                    pages.update(result.path("page"));
                }
            });
        };
        pages.onPage = load;
        filter.addActionListener(event -> load.accept(0));
        refresh(corrections, box);
        load.accept(0);
    }

    private static String correctionField(JsonNode row) {
        return "EVENT_YEAR".equals(value(row, "field")) ? "Event year" : "Population count";
    }

    private String describeCorrection(JsonNode row) {
        return "Field: " + correctionField(row) + "\n\n" + describe(row, List.of(
                text("targetLabel", "Record"), text("villageId", "Village ID"),
                text("previousValue", "Original value"), text("proposedValue", "Proposed value"),
                text("evidenceUrl", "Evidence URL"), text("submittedBy", "Submitted by"), text("submittedAt", "Submitted"),
                text("status", "Status"), text("reviewedBy", "Reviewed by"), text("reviewedAt", "Reviewed"),
                text("reviewNote", "Review note")));
    }

    private void decide(JsonNode row, boolean approve, Runnable saved) {
        if (!"PENDING".equals(value(row, "status"))) {
            status.setText("Select a pending correction.");
            return;
        }
        DesktopApi.Account reviewer = account;
        edit(approve ? "Approve correction" : "Reject correction", approve ? "Approve and publish" : "Reject",
                List.of(approve ? text("note", "Review note") : required("note", "Reason for rejection")),
                NullNode.getInstance(), "Original value: " + value(row, "previousValue") + "\nProposed value: " + value(row, "proposedValue")
                        + "\nSource: " + value(row, "evidenceUrl"),
                data -> {
                    data.put("decision", approve ? "APPROVE" : "REJECT");
                    return api.send("PUT", CORRECTIONS + "/" + value(row, "id") + "/decision", data, reviewer);
                }, ignored -> {
                    saved.run();
                    status.setText(approve ? "Correction approved and published." : "Correction rejected.");
                });
    }

    private void loadStatistics() {
        Rows rows = new Rows(List.of(column("governorate", "Governorate"), column("villagesCount", "Villages"),
                column("totalLandmarksCount", "Landmarks"), column("totalLatestPopulation", "Latest population total")),
                "Governorate statistics");
        JPanel report = panel(new BorderLayout(6, 8));
        report.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        report.add(heading("Governorate statistics", 29), BorderLayout.NORTH);
        report.add(rows.scrolling());
        refresh(statistics, report);
        fetch(() -> api.get(VILLAGES + "/stats/governorates", null), rows::setRows);
    }

    private final class VillageDirectory extends JPanel {
        private final Rows rows = new Rows(VILLAGE_COLUMNS, "Villages");
        private final JTextField search = new JTextField(16);
        private final JTextField governorate = new JTextField(12);
        private final JComboBox<String> sort = new JComboBox<>(new String[] {"Arabic name", "English name", "Newest first"});
        private final PageControls pages = new PageControls();
        private final JButton add = button("Add village", () -> editVillage(null));
        private final Consumer<JsonNode> selected;

        VillageDirectory(String selectLabel, Consumer<JsonNode> selected, boolean fullPage) {
            super(new BorderLayout(6, 8));
            this.selected = selected;
            setBackground(PAPER);
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            JPanel top = panel(new BorderLayout(4, 7));
            if (fullPage) top.add(banner(), BorderLayout.NORTH);
            search.setToolTipText("Search by name or enter # followed by a village ID.");
            JPanel filters = actions(labelFor("Name or #ID", search), search,
                    labelFor("Governorate", governorate), governorate, labelFor("Sort by", sort), sort,
                    button("Search", () -> load(0)));
            top.add(filters);
            add(top, BorderLayout.NORTH);
            add(rows.scrolling(), BorderLayout.CENTER);
            JPanel commands = actions(button(selectLabel, () -> withSelection(rows, selected)));
            if (fullPage) {
                add.setVisible(account != null);
                commands.add(add);
            }
            commands.add(pages.controls);
            add(commands, BorderLayout.SOUTH);
            pages.onPage = this::load;
            search.addActionListener(event -> load(0));
            governorate.addActionListener(event -> load(0));
            rows.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2) withSelection(rows, selected);
                }
            });
        }

        void load(int page) {
            String query = search.getText().strip();
            int sequence = ++pages.request;
            if (query.matches("#[1-9][0-9]*")) {
                fetch(() -> api.get(VILLAGES + "/" + query.substring(1), null), row -> {
                    if (sequence == pages.request) selected.accept(row);
                });
                return;
            }
            String ordering = switch (sort.getSelectedIndex()) {
                case 1 -> "currentNameEn,asc&sort=id,asc";
                case 2 -> "id,desc";
                default -> "currentNameAr,asc&sort=id,asc";
            };
            String path = VILLAGES + "?page=" + page + "&size=16&sort=" + ordering
                    + "&search=" + DesktopApi.encode(query) + "&governorate=" + DesktopApi.encode(governorate.getText().strip());
            fetch(() -> api.get(path, null), result -> {
                if (sequence != pages.request) return;
                JsonNode metadata = result.path("page");
                if (page > 0 && page >= metadata.path("totalPages").asInt()) {
                    load(Math.max(0, metadata.path("totalPages").asInt() - 1));
                    return;
                }
                rows.setRows(result.path("content"));
                pages.update(metadata);
            });
        }
    }

    private static final class PageControls {
        private int page;
        private int request;
        private Consumer<Integer> onPage;
        private final JButton previous = button("Previous", () -> onPage.accept(page - 1));
        private final JButton next = button("Next", () -> onPage.accept(page + 1));
        private final JLabel label = new JLabel("Loading…");
        private final JPanel controls = actions(previous, label, next);

        PageControls() {
            previous.setEnabled(false);
            next.setEnabled(false);
        }

        void update(JsonNode metadata) {
            page = metadata.path("number").asInt();
            int pages = metadata.path("totalPages").asInt();
            label.setText(metadata.path("totalElements").asLong() + " results" +
                    (pages > 1 ? "  ·  Page " + (page + 1) + " of " + pages : ""));
            previous.setEnabled(page > 0);
            next.setEnabled(page + 1 < pages);
        }
    }

    private JPanel banner() {
        URL resource = getClass().getResource("/desktop/village-hero.jpg");
        Image image = resource == null ? null : new ImageIcon(resource).getImage();
        JPanel banner = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    if (image != null) {
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        int height = Math.max(getHeight(), getWidth() * image.getHeight(null) / image.getWidth(null));
                        g.drawImage(image, 0, (getHeight() - height) / 2, getWidth(), height, null);
                    }
                    g.setPaint(new GradientPaint(0, 0, new Color(20, 34, 24, 237), getWidth(), 0, new Color(20, 34, 24, 25)));
                    g.fillRect(0, 0, getWidth(), getHeight());
                } finally {
                    g.dispose();
                }
            }
        };
        banner.setBackground(OLIVE);
        banner.setPreferredSize(new Dimension(0, 174));
        JLabel caption = heading("Explore Palestinian villages", 38);
        caption.setForeground(Color.WHITE);
        caption.setBorder(BorderFactory.createEmptyBorder(0, 25, 0, 12));
        banner.add(caption, BorderLayout.WEST);
        return banner;
    }

    private void edit(String title, String button, List<Field> fields, JsonNode initial, String context,
                      RequestAction submit, Consumer<JsonNode> success) {
        DesktopEditor editor = new DesktopEditor(this, title, button, fields, initial, context, (data, modal) ->
                work(() -> submit.send(data), result -> {
                    modal.dispose();
                    success.accept(result);
                }, error -> modal.failed(error.getMessage())));
        editor.setVisible(true);
    }

    private void delete(String path, String prompt, Runnable done) {
        if (JOptionPane.showConfirmDialog(this, prompt, "Confirm deletion", JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        DesktopApi.Account actor = account;
        fetch(() -> api.send("DELETE", path, null, actor), ignored -> {
            done.run();
            status.setText("Record deleted.");
        });
    }

    private void fetch(Callable<JsonNode> task, Consumer<JsonNode> onSuccess) {
        work(task, onSuccess, error -> {
            status.setText(error.getMessage());
            JOptionPane.showMessageDialog(this, error.getMessage(), "Qaryati", JOptionPane.WARNING_MESSAGE);
        });
    }

    private void work(Callable<JsonNode> task, Consumer<JsonNode> onSuccess, Consumer<Throwable> onFailure) {
        DesktopApi.Account snapshot = account;
        status.setText("Working…");
        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    JsonNode result = get();
                    if ("Working…".equals(status.getText())) status.setText("Ready");
                    onSuccess.accept(result);
                } catch (ExecutionException ex) {
                    Throwable failure = ex.getCause();
                    if (failure instanceof DesktopApi.RequestFailure failed && failed.status() == 401
                            && snapshot != null && snapshot == account) updateAccount(null);
                    onFailure.accept(failure);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    onFailure.accept(ex);
                }
            }
        }.execute();
    }

    private void withSelection(Rows rows, Consumer<JsonNode> selected) {
        JsonNode row = rows.selected();
        if (row == null) status.setText("Select a row first.");
        else selected.accept(row);
    }

    private void showText(String title, String content) {
        JScrollPane area = textBox(content);
        area.setPreferredSize(new Dimension(555, 316));
        JOptionPane.showMessageDialog(this, area, title, JOptionPane.PLAIN_MESSAGE);
    }

    private static String describe(JsonNode row, List<Field> fields) {
        StringJoiner details = new StringJoiner("\n\n");
        for (Field field : fields) {
            String text = value(row, field.key());
            details.add(field.label() + ": " + (text.isEmpty() ? "—" : text));
        }
        return details.toString();
    }

    private static JLabel labelFor(String text, JComponent input) {
        JLabel label = new JLabel(text);
        label.setLabelFor(input);
        return label;
    }

    private static void refresh(JPanel target, JComponent content) {
        target.removeAll();
        target.add(content, BorderLayout.CENTER);
        target.revalidate();
        target.repaint();
    }

    @FunctionalInterface
    private interface RequestAction {
        JsonNode send(Map<String, Object> data) throws Exception;
    }
}
