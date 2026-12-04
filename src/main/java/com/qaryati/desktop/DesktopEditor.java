package com.qaryati.desktop;

import com.fasterxml.jackson.databind.JsonNode;
import com.qaryati.desktop.DesktopFields.Field;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

final class DesktopEditor extends JDialog {
    private final JButton save;
    private final JButton cancel;
    private final JTextArea error = new JTextArea(2, 32);

    DesktopEditor(JFrame owner, String title, String buttonLabel, List<Field> fields, JsonNode initial,
                  String context, BiConsumer<Map<String, Object>, DesktopEditor> submit) {
        super(owner, title, true);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        List<JComponent> controls = new ArrayList<>();
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(4, 4, 4, 4);
        constraints.anchor = GridBagConstraints.NORTHWEST;
        int row = 0;
        for (Field field : fields) {
            JComponent input = control(field, initial.path(field.key()).asText(""));
            controls.add(input);
            JLabel label = new JLabel(field.label() + (field.required() ? " *" : ""));
            label.setLabelFor(input);
            constraints.gridy = row++;
            constraints.gridx = 0;
            constraints.fill = GridBagConstraints.NONE;
            constraints.weightx = 0;
            form.add(label, constraints);
            constraints.gridx = 1;
            constraints.weightx = 1;
            constraints.fill = GridBagConstraints.HORIZONTAL;
            form.add(input instanceof JTextArea ? new JScrollPane(input) : input, constraints);
        }

        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        if (!context.isBlank()) {
            JTextArea contextArea = new JTextArea(context);
            contextArea.setWrapStyleWord(true);
            contextArea.setLineWrap(true);
            contextArea.setEditable(false);
            contextArea.setOpaque(false);
            contextArea.setColumns(44);
            body.add(contextArea, BorderLayout.NORTH);
        }
        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        body.add(scroll, BorderLayout.CENTER);

        JPanel below = new JPanel(new BorderLayout());
        error.setForeground(new Color(0x982f27));
        error.setOpaque(false);
        error.setEditable(false);
        error.setWrapStyleWord(true);
        error.setLineWrap(true);
        error.getAccessibleContext().setAccessibleName("Validation message");
        below.add(error, BorderLayout.CENTER);
        cancel = DesktopWidgets.button("Cancel", this::dispose);
        save = DesktopWidgets.button(buttonLabel, () -> {
            Map<String, Object> values = new LinkedHashMap<>();
            try {
                for (int index = 0; index < fields.size(); index++) {
                    Field field = fields.get(index);
                    values.put(field.key(), value(field, controls.get(index)));
                }
            } catch (IllegalArgumentException ex) {
                failed(ex.getMessage());
                return;
            }
            error.setText("");
            setBusy(true);
            submit.accept(values, this);
        });
        below.add(DesktopWidgets.actions(save, cancel), BorderLayout.EAST);
        body.add(below, BorderLayout.SOUTH);
        setContentPane(body);
        getRootPane().setDefaultButton(save);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        Rectangle screen = owner.getGraphicsConfiguration().getBounds();
        setSize(Math.max(485, Math.min(680, getWidth())), Math.min(getHeight(), screen.height * 3 / 4));
        setLocationRelativeTo(owner);
    }

    void failed(String message) {
        error.setText(message);
        setBusy(false);
    }

    private void setBusy(boolean busy) {
        save.setEnabled(!busy);
        cancel.setEnabled(!busy);
        setDefaultCloseOperation(busy ? DO_NOTHING_ON_CLOSE : DISPOSE_ON_CLOSE);
    }

    private JComponent control(Field field, String initial) {
        return switch (field.kind()) {
            case MULTILINE -> {
                JTextArea area = new JTextArea(initial, 3, 24);
                area.setLineWrap(true);
                area.setWrapStyleWord(true);
                yield area;
            }
            case PASSWORD -> new JPasswordField(24);
            case CHOICE -> {
                JComboBox<String> choices = new JComboBox<>(field.choices().toArray(String[]::new));
                choices.setSelectedItem(initial);
                yield choices;
            }
            default -> new JTextField(initial, 24);
        };
    }

    private Object value(Field field, JComponent input) {
        String text;
        if (input instanceof JPasswordField password) {
            char[] characters = password.getPassword();
            try {
                text = new String(characters);
            } finally {
                Arrays.fill(characters, '\0');
            }
        } else if (input instanceof JComboBox<?> choice) {
            text = String.valueOf(choice.getSelectedItem()).strip();
        } else {
            text = ((javax.swing.text.JTextComponent) input).getText().strip();
        }
        if (text.isBlank() && field.required()) {
            throw new IllegalArgumentException(field.label() + " is required.");
        }
        if (text.isEmpty()) {
            return null;
        }
        try {
            return switch (field.kind()) {
                case INTEGER -> Integer.valueOf(text);
                case DECIMAL -> {
                    double number = Double.parseDouble(text);
                    if (!Double.isFinite(number)) {
                        throw new NumberFormatException();
                    }
                    yield number;
                }
                default -> text;
            };
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter a valid number for " + field.label().toLowerCase(java.util.Locale.ENGLISH) + ".");
        }
    }
}
