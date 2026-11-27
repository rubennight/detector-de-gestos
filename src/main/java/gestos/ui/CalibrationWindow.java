package gestos.ui;

import gestos.App;
import gestos.Config;
import gestos.GestureEngine;
import gestos.ui.Settings.Kind;
import gestos.ui.Settings.Section;
import gestos.ui.Settings.Setting;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Ventana de calibracion: panel "En vivo" a la izquierda y los ajustes por seccion a la derecha.
 * Los cambios se aplican al momento (el motor recarga su configuracion) y se guardan en
 * config.properties solo al pulsar Guardar. Los ajustes de camara piden reiniciar el detector.
 */
public final class CalibrationWindow extends JFrame {

    private final App app;
    private final Config cfg;
    private final LivePanel live;
    private final Timer repaintTimer;
    private final Timer applyTimer;
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, String> saved = new HashMap<>();   // valores tal como estan en el archivo
    private final List<Section> sections = Settings.all();
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final List<NavItem> nav = new ArrayList<>();
    private int currentSection;
    private boolean cameraDirty;

    private final JLabel dirtyLabel = Theme.label(" ", Theme.font(Font.PLAIN, 12.5f), Theme.MUTED);
    private final Controls.Switch testSwitch = new Controls.Switch();
    private final Controls.Switch previewSwitch = new Controls.Switch();
    private final JButton restartButton = Theme.button("Reiniciar detector", true);
    private boolean testModeBefore;

    public CalibrationWindow(App app) {
        super("Calibración · Detector de gestos");
        this.app = app;
        this.cfg = app.config();
        this.live = new LivePanel(cfg, app.engine().status());

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setIconImage(StatusIcon.render(32, app.engine().status(), false));
        getContentPane().setBackground(Theme.BG);
        setLayout(new BorderLayout());
        add(header(), BorderLayout.NORTH);
        add(live, BorderLayout.WEST);
        add(body(), BorderLayout.CENTER);
        add(footer(), BorderLayout.SOUTH);
        setMinimumSize(new Dimension(900, 640));
        setSize(1060, 760);

        repaintTimer = new Timer(50, e -> live.repaint());
        applyTimer = new Timer(180, e -> app.applyConfig());
        applyTimer.setRepeats(false);

        app.engine().addListener(new GestureEngine.Listener() {
            @Override
            public void onStatus(GestureEngine.Status s) {
                live.setStatus(s);
            }

            @Override
            public void onAction(String description) {
                live.setAction(description);
            }

            @Override
            public void onFrame(GestureEngine.Frame f) {
                live.setFrame(f);
            }
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }
        });
    }

    /** Muestra la ventana (o la trae al frente) con los valores actuales. */
    public void open() {
        if (!isVisible()) {
            snapshotSaved();
            rows.forEach(Row::refresh);
            updateDirty();
            testModeBefore = app.testMode();
            testSwitch.setOn(testModeBefore);
            previewSwitch.setOn(app.previewOn());
            setLocationRelativeTo(null);
            repaintTimer.start();
        }
        setVisible(true);
        setState(NORMAL);
        toFront();
    }

    private void close() {
        if (isDirty()) {
            int r = JOptionPane.showConfirmDialog(this,
                    "Tienes cambios sin guardar. ¿Guardarlos en config.properties?",
                    "Calibración", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (r == JOptionPane.CANCEL_OPTION || r == JOptionPane.CLOSED_OPTION) return;
            if (r == JOptionPane.YES_OPTION) {
                if (!save()) return;
            } else {
                discard();
            }
        }
        // El modo prueba es solo para calibrar: al cerrar vuelve a como estaba.
        if (app.testMode() != testModeBefore) app.setTestMode(testModeBefore);
        repaintTimer.stop();
        setVisible(false);
    }

    // ------------------------------------------------------------------ partes

    private JComponent header() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(14, 20, 14, 20)));
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(Theme.label("Calibración", Theme.font(Font.BOLD, 19), Theme.TEXT));
        titles.add(Box.createVerticalStrut(2));
        titles.add(Theme.label("Los cambios se aplican al momento. Guarda para conservarlos.",
                Theme.font(Font.PLAIN, 12.5f), Theme.MUTED));
        p.add(titles, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 6));
        right.setOpaque(false);
        JLabel testLabel = Theme.label("Modo prueba", Theme.font(Font.PLAIN, 13), Theme.TEXT);
        testLabel.setToolTipText("Reconoce los gestos pero no toca tu PC. Se desactiva al cerrar esta ventana.");
        testSwitch.setToolTipText(testLabel.getToolTipText());
        testSwitch.onChange(() -> {
            boolean now = app.setTestMode(testSwitch.isOn());
            testSwitch.setOn(now);
        });
        JLabel prevLabel = Theme.label("Vista de cámara", Theme.font(Font.PLAIN, 13), Theme.TEXT);
        previewSwitch.onChange(() -> app.setPreview(previewSwitch.isOn()));
        right.add(testLabel);
        right.add(testSwitch);
        right.add(Box.createHorizontalStrut(12));
        right.add(prevLabel);
        right.add(previewSwitch);
        p.add(right, BorderLayout.EAST);
        return p;
    }

    private JComponent body() {
        JPanel side = new JPanel();
        side.setBackground(Theme.BG);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(BorderFactory.createEmptyBorder(14, 10, 14, 10));
        side.setPreferredSize(new Dimension(190, 10));
        for (int i = 0; i < sections.size(); i++) {
            Section s = sections.get(i);
            int idx = i;
            NavItem item = new NavItem(s.title(), () -> showSection(idx));
            nav.add(item);
            side.add(item);
            side.add(Box.createVerticalStrut(2));
            content.add(Theme.scroll(sectionPanel(s), Theme.BG), String.valueOf(i));
        }
        side.add(Box.createVerticalGlue());
        content.setBackground(Theme.BG);
        showSection(0);

        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        p.add(side, BorderLayout.WEST);
        p.add(content, BorderLayout.CENTER);
        p.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, Theme.BORDER));
        return p;
    }

    private void showSection(int i) {
        currentSection = i;
        cards.show(content, String.valueOf(i));
        // cada seccion empieza arriba
        javax.swing.JScrollPane sp = (javax.swing.JScrollPane) content.getComponent(i);
        SwingUtilities.invokeLater(() -> sp.getVerticalScrollBar().setValue(0));
        for (int k = 0; k < nav.size(); k++) nav.get(k).setSelected(k == i);
    }

    private JComponent sectionPanel(Section s) {
        TrackingPanel p = new TrackingPanel();
        p.setBackground(Theme.BG);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(18, 22, 24, 22));
        JLabel title = Theme.label(s.title(), Theme.font(Font.BOLD, 17), Theme.TEXT);
        title.setAlignmentX(LEFT_ALIGNMENT);
        p.add(title);
        p.add(Box.createVerticalStrut(6));
        var intro = Theme.help(s.intro());
        intro.setAlignmentX(LEFT_ALIGNMENT);
        intro.setFont(Theme.font(Font.PLAIN, 13));
        p.add(intro);
        p.add(Box.createVerticalStrut(14));
        for (Setting st : s.settings()) {
            Row r = new Row(st, s.needsRestart());
            rows.add(r);
            r.setAlignmentX(LEFT_ALIGNMENT);
            p.add(r);
            p.add(Box.createVerticalStrut(8));
        }
        if (s.needsRestart()) {
            JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 8));
            bar.setOpaque(false);
            bar.setAlignmentX(LEFT_ALIGNMENT);
            restartButton.addActionListener(e -> {
                app.restartDetector();
                cameraDirty = false;
                updateDirty();
                restartButton.setText("Reiniciando…");
                Timer t = new Timer(2500, ev -> restartButton.setText("Reiniciar detector"));
                t.setRepeats(false);
                t.start();
            });
            bar.add(restartButton);
            p.add(bar);
        }
        p.add(Box.createVerticalGlue());
        return p;
    }

    private JComponent footer() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Theme.BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 20, 10, 20)));
        p.add(dirtyLabel, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        JButton reset = Theme.button("Restaurar sección", false);
        reset.setToolTipText("Vuelve los ajustes de esta sección a sus valores de fábrica");
        reset.addActionListener(e -> restoreSection());
        JButton discard = Theme.button("Descartar cambios", false);
        discard.addActionListener(e -> discard());
        JButton save = Theme.button("Guardar", true);
        save.addActionListener(e -> save());
        buttons.add(reset);
        buttons.add(discard);
        buttons.add(save);
        p.add(buttons, BorderLayout.EAST);
        return p;
    }

    // ---------------------------------------------------------------- acciones

    private void restoreSection() {
        Section s = sections.get(currentSection);
        for (Row r : rows) {
            if (s.settings().contains(r.setting)) r.resetToDefault();
        }
        changed(s.needsRestart());
    }

    private void discard() {
        try {
            cfg.reloadFromFile();
        } catch (IOException e) {
            error("No pude leer config.properties: " + e.getMessage());
            return;
        }
        rows.forEach(Row::refresh);
        app.applyConfig();
        updateDirty();
    }

    private boolean save() {
        try {
            cfg.save();
        } catch (IOException e) {
            error("No pude guardar config.properties: " + e.getMessage());
            return false;
        }
        snapshotSaved();
        updateDirty();
        return true;
    }

    private void error(String msg) {
        JOptionPane.showMessageDialog(this, msg, "Calibración", JOptionPane.ERROR_MESSAGE);
    }

    /** Un ajuste cambio: se aplica en vivo (con una pequena espera para no recargar en cada pixel). */
    private void changed(boolean camera) {
        if (camera) cameraDirty = true;
        else applyTimer.restart();
        updateDirty();
    }

    private void snapshotSaved() {
        saved.clear();
        for (Row r : rows) saved.put(r.setting.key(), r.currentValue());
    }

    private boolean isDirty() {
        for (Row r : rows) {
            if (!r.currentValue().equals(saved.get(r.setting.key()))) return true;
        }
        return false;
    }

    private void updateDirty() {
        boolean d = isDirty();
        String text = d ? "●  Cambios sin guardar (ya se están aplicando)" : "Todo guardado";
        if (cameraDirty) text = "●  Reinicia el detector para aplicar los cambios de cámara";
        dirtyLabel.setText(text);
        dirtyLabel.setForeground(d || cameraDirty ? Theme.AMBER : Theme.FAINT);
        for (Row r : rows) r.updateReset();
    }

    // ------------------------------------------------------------------ filas

    /** Una fila de ajuste: nombre, ayuda, control, valor y "volver al de fabrica". */
    private final class Row extends JPanel {
        final Setting setting;
        final boolean camera;
        private Controls.Slider slider;
        private Controls.Switch toggle;
        private Controls.Segmented segmented;
        private JTextField field;
        private final JLabel valueLabel = Theme.label("", Theme.font(Font.BOLD, 12.5f), Theme.TEXT);
        private final Controls.ResetButton reset;
        private boolean refreshing;

        Row(Setting s, boolean camera) {
            this.setting = s;
            this.camera = camera;
            // Arriba: nombre a la izquierda; valor o control + "restablecer" a la derecha.
            // Debajo: la ayuda a todo el ancho y, en los numericos, el deslizador a todo el ancho.
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBackground(Theme.SURFACE);
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 10));

            JPanel top = new JPanel(new BorderLayout(12, 0));
            top.setOpaque(false);
            top.setAlignmentX(LEFT_ALIGNMENT);
            JLabel name = Theme.label(s.label(), Theme.font(Font.BOLD, 13.5f), Theme.TEXT);
            top.add(name, BorderLayout.CENTER);
            add(top);
            if (!s.help().isEmpty()) {
                add(Box.createVerticalStrut(3));
                var help = Theme.help(s.help());
                help.setAlignmentX(LEFT_ALIGNMENT);
                add(help);
            }

            JPanel ctl = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            ctl.setOpaque(false);
            reset = new Controls.ResetButton(this::resetToDefaultAndApply);
            switch (s.kind()) {
                case NUM -> {
                    slider = new Controls.Slider(s.min(), s.max(), s.step());
                    slider.onChange(() -> userChanged(format(slider.value())));
                    valueLabel.setHorizontalAlignment(SwingConstants.RIGHT);
                    ctl.add(valueLabel);
                    JPanel sl = new JPanel(new BorderLayout(10, 0));
                    sl.setOpaque(false);
                    sl.setAlignmentX(LEFT_ALIGNMENT);
                    sl.add(Theme.label(display(s.min()), Theme.font(Font.PLAIN, 11), Theme.FAINT), BorderLayout.WEST);
                    sl.add(slider, BorderLayout.CENTER);
                    sl.add(Theme.label(display(s.max()), Theme.font(Font.PLAIN, 11), Theme.FAINT), BorderLayout.EAST);
                    add(Box.createVerticalStrut(6));
                    add(sl);
                }
                case BOOL -> {
                    toggle = new Controls.Switch();
                    toggle.onChange(() -> userChanged(String.valueOf(toggle.isOn())));
                    ctl.add(toggle);
                }
                case CHOICE, RESOLUTION -> {
                    segmented = new Controls.Segmented(s.options());
                    segmented.onChange(() -> userChanged(segmented.value()));
                    ctl.add(segmented);
                }
                case TEXT -> {
                    field = new JTextField(16);
                    field.setFont(Theme.font(Font.PLAIN, 13));
                    field.setBackground(Theme.BG);
                    field.setForeground(Theme.TEXT);
                    field.setCaretColor(Theme.TEXT);
                    field.setBorder(BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(Theme.BORDER),
                            BorderFactory.createEmptyBorder(5, 8, 5, 8)));
                    field.getDocument().addDocumentListener(new DocumentListener() {
                        public void insertUpdate(DocumentEvent e) { userChanged(field.getText().trim()); }
                        public void removeUpdate(DocumentEvent e) { userChanged(field.getText().trim()); }
                        public void changedUpdate(DocumentEvent e) { }
                    });
                    ctl.add(field);
                }
            }
            ctl.add(reset);
            top.add(ctl, BorderLayout.EAST);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Theme.smooth(g);
            g2.setColor(getBackground());
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g2.dispose();
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        // --- valores

        private boolean isResolution() {
            return Settings.RES_KEY.equals(setting.key());
        }

        String currentValue() {
            if (isResolution()) return cfg.str("camera.width") + "x" + cfg.str("camera.height");
            return cfg.str(setting.key());
        }

        String defaultValue() {
            if (isResolution()) return Config.defaultOf("camera.width") + "x" + Config.defaultOf("camera.height");
            return Config.defaultOf(setting.key());
        }

        private void write(String v) {
            if (isResolution()) {
                String[] wh = v.split("x");
                cfg.set("camera.width", wh[0]);
                cfg.set("camera.height", wh[1]);
            } else {
                cfg.set(setting.key(), v);
            }
        }

        private void userChanged(String v) {
            if (refreshing) return;
            write(v);
            if (slider != null) valueLabel.setText(display(slider.value()));
            changed(camera);
        }

        /** Pinta el control con el valor de la configuracion (sin disparar cambios). */
        void refresh() {
            refreshing = true;
            String v = currentValue();
            switch (setting.kind()) {
                case NUM -> {
                    double d = parse(v, parse(defaultValue(), setting.min()));
                    slider.setValue(d, false);
                    slider.setMark(parse(defaultValue(), Double.NaN));
                    valueLabel.setText(display(slider.value()));
                }
                case BOOL -> toggle.setOn(Boolean.parseBoolean(v));
                case CHOICE, RESOLUTION -> segmented.setValue(v);
                case TEXT -> {
                    if (!field.getText().trim().equals(v)) field.setText(v);
                }
            }
            refreshing = false;
            updateReset();
        }

        void resetToDefault() {
            write(defaultValue());
            refresh();
        }

        private void resetToDefaultAndApply() {
            resetToDefault();
            changed(camera);
        }

        void updateReset() {
            reset.setShown(!sameValue(currentValue(), defaultValue()));
        }

        private boolean sameValue(String a, String b) {
            if (setting.kind() == Kind.NUM) {
                try {
                    return Math.abs(Double.parseDouble(a) - Double.parseDouble(b)) < 1e-9;
                } catch (NumberFormatException e) {
                    return a.equals(b);
                }
            }
            return a.equalsIgnoreCase(b);
        }

        // --- formato de numeros

        private int decimals() {
            double st = setting.step();
            if (st >= 1) return 0;
            int d = 0;
            while (d < 6 && Math.abs(st * Math.pow(10, d) - Math.round(st * Math.pow(10, d))) > 1e-9) d++;
            return d;
        }

        private String format(double v) {
            int d = decimals();
            return d == 0 ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%." + d + "f", v);
        }

        private String display(double v) {
            String u = setting.unit();
            return format(v) + (u.isEmpty() ? "" : (u.equals("×") ? "×" : " " + u));
        }
    }

    private static double parse(String v, double fallback) {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ------------------------------------------------------------ navegacion

    private static final class NavItem extends JComponent {
        private final String text;
        private boolean selected, hot;

        NavItem(String text, Runnable onClick) {
            this.text = text;
            setFont(Theme.font(Font.PLAIN, 13.5f));
            setPreferredSize(new Dimension(170, 34));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    onClick.run();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hot = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hot = false;
                    repaint();
                }
            });
        }

        void setSelected(boolean s) {
            selected = s;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Theme.smooth(g);
            if (selected || hot) {
                g2.setColor(selected ? Theme.SURFACE_2 : Theme.SURFACE);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            }
            if (selected) {
                g2.setColor(Theme.ACCENT);
                g2.fillRoundRect(0, 8, 3, getHeight() - 16, 3, 3);
            }
            g2.setFont(selected ? getFont().deriveFont(Font.BOLD) : getFont());
            g2.setColor(selected ? Theme.TEXT : Theme.MUTED);
            var fm = g2.getFontMetrics();
            g2.drawString(text, 14, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    /** Panel que se ajusta al ancho del scroll (para que el texto de ayuda haga saltos de linea). */
    private static final class TrackingPanel extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return r.height - 32;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
