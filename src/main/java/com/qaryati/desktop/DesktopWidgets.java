package com.qaryati.desktop;

import com.fasterxml.jackson.databind.JsonNode;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

final class DesktopWidgets {
    static final Color PAPER = new Color(0xf8f7f2);
    static final Color INK = new Color(0x282e25);
    static final Color OLIVE = new Color(0x35513a);
    static final Color RUST = new Color(0xa25332);
    static final Color LINE = new Color(0xdce1d7);

    record Column(String title, Function<JsonNode, String> value) { }

    private DesktopWidgets() { }

    static JPanel panel(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(PAPER);
        return panel;
    }

    static JPanel actions(Component... components) {
        JPanel row = panel(new FlowLayout(FlowLayout.LEFT, 8, 5));
        for (Component component : components) {
            row.add(component);
        }
        return row;
    }

    static JButton button(String title, Runnable action) {
        JButton button = new JButton(title);
        button.putClientProperty("html.disable", true);
        button.addActionListener(event -> action.run());
        return button;
    }

    static JLabel heading(String text, int size) {
        JLabel label = plainLabel(text);
        label.setForeground(INK);
        label.setFont(new Font(Font.SERIF, Font.PLAIN, size));
        return label;
    }

    static JLabel plainLabel(String text) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(text);
        return label;
    }

    static String value(JsonNode row, String key) {
        return row.path(key).asText("");
    }

    static boolean hasValue(JsonNode row, String key) {
        return !value(row, key).isBlank();
    }

    static String villageName(JsonNode row) {
        for (String key : List.of("currentNameEn", "nameEn", "currentNameAr", "nameAr")) {
            if (hasValue(row, key)) {
                return value(row, key);
            }
        }
        return "";
    }

    static Column column(String field, String title) {
        return new Column(title, row -> value(row, field));
    }

    static JScrollPane textBox(String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setMargin(new Insets(12, 12, 12, 12));
        area.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        return scroll;
    }

    static final class Rows extends JTable {
        private final List<JsonNode> records = new ArrayList<>();
        private final AbstractTableModel rowsModel;

        Rows(List<Column> columns, String accessibleName) {
            rowsModel = new AbstractTableModel() {
                @Override
                public int getRowCount() { return records.size(); }

                @Override
                public int getColumnCount() { return columns.size(); }

                @Override
                public String getColumnName(int column) { return columns.get(column).title(); }

                @Override
                public Object getValueAt(int row, int column) {
                    return columns.get(column).value().apply(records.get(row));
                }
            };
            setModel(rowsModel);
            setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            setRowHeight(29);
            setFillsViewportHeight(true);
            setShowVerticalLines(false);
            setGridColor(LINE);
            DefaultTableCellRenderer cells = new DefaultTableCellRenderer();
            cells.putClientProperty("html.disable", true);
            setDefaultRenderer(Object.class, cells);
            DefaultTableCellRenderer headers = new DefaultTableCellRenderer();
            headers.putClientProperty("html.disable", true);
            headers.setBackground(LINE);
            headers.setFont(getTableHeader().getFont().deriveFont(Font.BOLD));
            getTableHeader().setDefaultRenderer(headers);
            setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
            getTableHeader().setReorderingAllowed(false);
            getAccessibleContext().setAccessibleName(accessibleName);
        }

        void setRows(JsonNode data) {
            records.clear();
            data.forEach(records::add);
            rowsModel.fireTableDataChanged();
            if (!records.isEmpty()) {
                setRowSelectionInterval(0, 0);
            }
        }

        JsonNode selected() {
            int row = getSelectedRow();
            return row < 0 ? null : records.get(convertRowIndexToModel(row));
        }

        JScrollPane scrolling() {
            JScrollPane scroll = new JScrollPane(this);
            scroll.setBorder(BorderFactory.createLineBorder(LINE));
            return scroll;
        }
    }
}
