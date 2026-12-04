package com.qaryati.desktop;

import com.fasterxml.jackson.databind.JsonNode;

import javax.swing.*;
import java.awt.*;
import java.text.NumberFormat;
import java.util.Locale;

import static com.qaryati.desktop.DesktopWidgets.*;

final class PopulationChart extends JPanel {
    private final JsonNode years;

    PopulationChart(JsonNode years, String firstName, String secondName) {
        this.years = years;
        setBackground(Color.WHITE);
        setPreferredSize(new Dimension(Math.max(560, 95 + years.size() * 70), 225));
        getAccessibleContext().setAccessibleName("Recorded population, " + firstName + " and " + secondName
                + ". Exact values and sources appear in the table below.");
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            drawChart(g);
        } finally {
            g.dispose();
        }
    }

    private void drawChart(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        FontMetrics labels = g.getFontMetrics();
        long highest = 1;
        for (JsonNode row : years) {
            highest = Math.max(highest, Math.max(row.path("first").path("population").asLong(),
                    row.path("second").path("population").asLong()));
        }
        long step = (highest + 3) / 4;
        NumberFormat format = NumberFormat.getIntegerInstance(Locale.ENGLISH);
        int left = Math.max(60, labels.stringWidth(format.format(step * 4)) + 18);
        int top = 14;
        int baseline = getHeight() - 30;
        int height = baseline - top;
        for (int index = 0; index <= 4; index++) {
            int y = baseline - height * index / 4;
            g.setColor(LINE);
            g.drawLine(left, y, getWidth() - 12, y);
            g.setColor(INK);
            g.drawString(format.format(step * index), 8, y + 4);
        }
        g.setFont(g.getFont().deriveFont(Font.PLAIN, 12));
        double groupWidth = (double) (getWidth() - left - 12) / Math.max(years.size(), 1);
        for (int index = 0; index < years.size(); index++) {
            JsonNode row = years.get(index);
            int x = left + (int) ((index + 0.5) * groupWidth);
            bar(g, row.path("first"), x - 23, baseline, height, step * 4, OLIVE);
            bar(g, row.path("second"), x + 3, baseline, height, step * 4, RUST);
            String year = row.path("year").asText();
            g.setColor(INK);
            g.drawString(year, x - g.getFontMetrics().stringWidth(year) / 2, baseline + 19);
        }
    }

    private void bar(Graphics2D g, JsonNode reading, int x, int baseline, int height, long scale, Color colour) {
        if (!reading.isObject()) {
            return;
        }
        int size = Math.max(2, (int) Math.round(height * ((double) reading.path("population").asLong() / scale)));
        g.setColor(colour);
        g.fillRoundRect(x, baseline - size, 20, size, 4, 4);
    }
}
