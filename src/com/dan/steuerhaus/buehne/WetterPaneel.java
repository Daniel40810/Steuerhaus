package com.dan.steuerhaus.buehne;

import com.dan.fcombobox.FComboBox;
import com.dan.lauf.Buehne;
import com.dan.lauf.Wetterlage;
import com.dan.steuerhaus.thema.Faerber;
import com.dan.weather.Scenario;
import com.dan.weather.Weather;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Das Wetter in der Anwendung (seit Wetter W4, Wetter-Werkbuch 7; WF28 A, WF30 A, WF32 A): ein Abschnitt im Bedienfeld.
 * <ul>
 * <li><b>Wahl:</b> „Wetter der Szene“ (die Zeile {@code wetter} des Szenarios, ohne sie live), Live über Hooge, aus, die
 * Regiebücher der Regie, die eigenen der Ablage, die Aufzeichnungen der Ablage, die Lagen der freien Regie. Das Wetter liegt
 * über allen Ansichten – Betrachter, Rundgang, Kutschblick, Bord –, weil sie dieselbe Bühne zeigen.</li>
 * <li><b>Wind:</b> „Wind der Regie treibt das Bild“ – an: Wasser, Seegang am Auge, Bewuchs, Kutschen und Ton folgen der
 * Regie; aus: die Regie folgt dem Wind des Archivs (oder des Laufs), damit das Bild zum Seegang passt.</li>
 * <li><b>Aufzeichnen:</b> Live-Wetter in die Ablage (Datenbank WETTER oder Dateien).</li>
 * <li><b>Wetterkarte:</b> Lage, Wind mit Bft und Böen, Niederschlag, Sicht, Temperatur, Wolken, Luftdruck, Gewitter,
 * Schneedecke, nächste Lage, Quelle und Stand; dazu die Ablage.</li>
 * </ul>
 * Der Abschnitt liest die Bühne über einen Lieferanten (sie entsteht nach dem Bedienfeld) und frischt die Karte zweimal je
 * Sekunde auf ({@link #takt}).
 */
public final class WetterPaneel extends JPanel {
    /** Ein Eintrag der Wahl: Text und was er setzt (Text für {@link Buehne#setzeWetter}, oder eine Aufzeichnung). */
    record Wahl(String text, String wetter, com.dan.weather.db.Ablage.Aufzeichnung aufz) {
        @Override public String toString() { return text; }
    }

    static final String SZENE = "Wetter der Szene";

    private final Supplier<Buehne> buehne;
    private final FComboBox wahl = new FComboBox(new Object[0]);
    private final JCheckBox windRegie = new JCheckBox("Wind der Regie treibt das Bild");
    private final JCheckBox aufzeichnen = new JCheckBox("Live-Wetter aufzeichnen (alle 5 min)");
    private final JLabel karte = new JLabel(" ");
    private final JLabel ablage = new JLabel(" ");
    private boolean fuellt;
    private int takte;
    private String letzteKarte = "";
    private volatile boolean ablageGeholt;
    /** Seit W4: wird gerufen, wenn man „aufzeichnen“ umschaltet (die Anwendung merkt es sich). */
    public java.util.function.Consumer<Boolean> beiAufzeichnen;
    /** Seit W4: ob beim ersten Wetter aufgezeichnet werden soll (aus den Einstellungen). */
    public volatile boolean aufzeichnenVorgabe;

    public WetterPaneel(Supplier<Buehne> buehne) {
        this.buehne = buehne;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        Faerber.rolle(this, "flaeche");
        setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        wahl.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        for (JCheckBox c : new JCheckBox[] {windRegie, aufzeichnen}) {
            c.setOpaque(false);
            c.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            Faerber.rolle(c, "text");
        }
        karte.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        Faerber.rolle(karte, "text");
        ablage.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        Faerber.rolle(ablage, "leise");
        for (JComponent c : new JComponent[] {wahl, windRegie, aufzeichnen, karte, ablage}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(c);
        }
        fuellen(waehlbar(null));
        wahl.addActionListener(e -> { if (!fuellt) waehlen(); });
        windRegie.addActionListener(e -> {
            Buehne b = buehne.get();
            if (b != null) b.windRegie(windRegie.isSelected());
        });
        aufzeichnen.addActionListener(e -> {
            Buehne b = buehne.get();
            if (b != null) b.wetter().aufzeichnen(aufzeichnen.isSelected());
            if (beiAufzeichnen != null) beiAufzeichnen.accept(aufzeichnen.isSelected());
        });
    }

    /** Füllt die Wahl (im Faden der Oberfläche) und behält den gewählten Eintrag. */
    void fuellen(List<Wahl> eintraege) {
        fuellt = true;
        try {
            Object vorher = wahl.getSelectedItem();
            wahl.removeAllItems();
            for (Wahl w : eintraege) wahl.addItem(w);
            wahl.setSelectedIndex(0);
            if (vorher instanceof Wahl v)
                for (int i = 0; i < wahl.getItemCount(); i++) if (wahl.getItemAt(i) instanceof Wahl x && x.text.equals(v.text)) wahl.setSelectedIndex(i);
        } finally {
            fuellt = false;
        }
    }

    /** Die Einträge der Wahl (ohne Ablage, wenn wl null ist). */
    static List<Wahl> waehlbar(Wetterlage wl) {
        List<Wahl> l = new ArrayList<>();
        l.add(new Wahl(SZENE, null, null));
        l.add(new Wahl("Live: Hallig Hooge", "live", null));
        l.add(new Wahl("Wetter aus", "aus", null));
        for (Scenario s : Scenario.all()) l.add(new Wahl("Regiebuch: " + s.name(), s.name(), null));
        if (wl != null) {
            try {
                for (var b : wl.ablage().szenarien())
                    if (!"REGIE".equals(b.quelle())) l.add(new Wahl("Regiebuch (Ablage): " + b.name(), b.name(), null));
                for (var a : wl.ablage().aufzeichnungen())
                    if (a.staende() > 1 && !"PRUEFUNG".equals(a.art())) l.add(new Wahl("Aufzeichnung: " + a, null, a));
            } catch (Exception e) {
                com.dan.weather.db.Zugang.letzterFehler = "Ablage: " + e.getMessage();
            }
        }
        for (Weather.Phase p : Weather.Phase.values()) l.add(new Wahl("Lage: " + p.label, "lage " + p.name(), null));
        return l;
    }

    private void waehlen() {
        Buehne b = buehne.get();
        if (b == null || !(wahl.getSelectedItem() instanceof Wahl w)) return;
        Wetterlage wl = b.wetter();
        try {
            if (w.text.equals(SZENE)) {
                b.wetterDerSzene(true);
            } else {
                b.wetterDerSzene(false);
                if (w.aufz != null) {
                    wl.wiedergabe(w.aufz);
                    b.windRegie(true);
                } else b.windRegie(Buehne.setzeWetter(wl, w.wetter));
            }
        } catch (Exception e) {
            com.dan.weather.db.Zugang.letzterFehler = "Wetter: " + e.getMessage();
        }
        windRegie.setSelected(b.windRegie());
    }

    /**
     * Je Takt der Oberfläche (5 je s): zweimal je Sekunde die Karte. Beim ersten Mal mit Wetter öffnet ein Hintergrundfaden die
     * Ablage (bis 3 s, wenn die Datenbank nicht antwortet) und füllt danach die Wahl mit ihren Einträgen.
     */
    public void takt(Buehne b) {
        if (b == null || takte++ % 2 != 0) return;
        Wetterlage wl = b.wetterOffen();
        if (wl == null) return;
        if (!ablageGeholt) {
            ablageGeholt = true;
            if (aufzeichnenVorgabe) wl.aufzeichnen(true);
            Thread t = new Thread(() -> {
                List<Wahl> l = waehlbar(wl);
                javax.swing.SwingUtilities.invokeLater(() -> fuellen(l));
            }, "Wetter, Ablage");
            t.setDaemon(true);
            t.start();
        }
        if (windRegie.isSelected() != b.windRegie()) windRegie.setSelected(b.windRegie());
        if (aufzeichnen.isSelected() != wl.aufzeichnen()) aufzeichnen.setSelected(wl.aufzeichnen());
        aufzeichnen.setEnabled(wl.art() == Wetterlage.Art.LIVE);
        StringBuilder h = new StringBuilder("<html><table cellspacing=0 cellpadding=1>");
        List<String[]> zeilen = wl.karte();
        if (zeilen.isEmpty()) h.append("<tr><td>Wetter aus</td></tr>");
        for (String[] z : zeilen)
            h.append("<tr><td valign=top><i>").append(esc(z[0])).append("</i>&nbsp;</td><td>").append(esc(z[1])).append("</td></tr>");
        h.append("</table></html>");
        String k = h.toString();
        if (!k.equals(letzteKarte)) {
            karte.setText(k);
            letzteKarte = k;
        }
        var az = wl.aufzeichner();
        String fe = com.dan.weather.db.Zugang.letzterFehler;
        var ab = wl.ablageOffen();
        ablage.setText("<html>" + esc("Ablage: " + (ab == null ? "wird geöffnet …" : ab.name())) + (az != null ? "<br>" + esc(az.text()) : "")
                + (fe != null ? "<br>" + esc(fe) : "") + "</html>");
    }

    static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
}
