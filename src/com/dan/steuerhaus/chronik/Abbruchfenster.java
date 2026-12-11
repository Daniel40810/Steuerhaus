package com.dan.steuerhaus.chronik;

import com.dan.fframe.FFrame;
import com.dan.lauf.Kliffspiel;
import com.dan.steuerhaus.thema.Faerber;
import com.dan.steuerhaus.thema.Thema;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Seit Sylt 2 U8d: die Chronik der Abbrüche am Kliff – je Szenario mit Kliffgeschichte ({@code kliff/} im Archiv) die Abbrüche
 * mit Zeit, Ort und Menge; Doppelklick oder Eingabe springt ins Szenario, eine Minute vor den Abbruch, mit dem Blick von See
 * auf die Stelle. Esc schließt.
 */
public final class Abbruchfenster {

    /** Ein Abbruch in einem Szenario. */
    public record Zeile(String szenario, String szenarioName, Kliffspiel.Eintrag e) { }

    /** Was Doppelklick und Eingabe tun. */
    public interface Sprung { void zu(Zeile z); }

    public final FFrame fenster;
    public final JList<Zeile> liste;
    private final Sprung sprung;

    public Abbruchfenster(Window besitzer, String titel, List<Zeile> zeilen, ZoneId zone, Sprung sprung) {
        Thema t = Thema.aktuell();
        this.sprung = sprung;
        fenster = new FFrame(titel);
        fenster.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        Faerber.fenster(fenster, t);
        JPanel root = fenster.getComponentPane();
        root.setLayout(new BorderLayout());
        root.setBackground(t.grund);

        double vol = 0;
        for (Zeile z : zeilen) vol += z.e().volumen();
        JLabel kopf = new JLabel(String.format(Locale.GERMANY,
                "<html><b>%d Abbrüche</b>, zusammen %,.0f m³ · gerechnet im Nachlauf über das Archiv (physics.kliff), nicht beobachtet</html>",
                zeilen.size(), vol));
        kopf.setForeground(t.text);
        kopf.setBorder(BorderFactory.createEmptyBorder(10, 14, 8, 14));
        root.add(kopf, BorderLayout.NORTH);

        liste = new JList<>(zeilen.toArray(new Zeile[0]));
        liste.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        liste.setBackground(t.flaeche);
        liste.setForeground(t.text);
        liste.setSelectionBackground(t.primaer);
        liste.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMANY).withZone(zone);
        liste.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean fok) {
                Zeile z = (Zeile) v;
                Kliffspiel.Eintrag e = z.e();
                String s = String.format(Locale.GERMANY, "%-28s %s  N %,9.0f  %,7.1f m³  %3d Stücke  Pegel %+5.2f m  Auflauf %4.2f m",
                        z.szenarioName(), f.format(e.zeit()), e.nord(), e.volumen(), e.stuecke(), e.pegel(), e.auflauf());
                super.getListCellRendererComponent(l, s, i, sel, fok);
                setForeground(sel ? t.grund : e.volumen() >= 100 ? t.akzent : t.text);
                setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
                return this;
            }
        });
        liste.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent m) {
                if (m.getClickCount() == 2 && liste.getSelectedValue() != null) sprung.zu(liste.getSelectedValue());
            }
        });
        liste.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "abbruch.sprung");
        liste.getActionMap().put("abbruch.sprung", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent a) { if (liste.getSelectedValue() != null) sprung.zu(liste.getSelectedValue()); }
        });
        JScrollPane sp = new JScrollPane(liste);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(t.flaeche);
        root.add(sp, BorderLayout.CENTER);

        JLabel fuss = new JLabel("Doppelklick oder Eingabe: ins Szenario, eine Minute vor den Abbruch, Blick von See auf die Stelle · "
                + "hervorgehoben ab 100 m³ · Esc schließt");
        fuss.setForeground(t.leise);
        fuss.setBorder(BorderFactory.createEmptyBorder(8, 14, 10, 14));
        root.add(fuss, BorderLayout.SOUTH);

        Dimension d = new Dimension(1100, 720);
        if (besitzer != null && besitzer.getGraphicsConfiguration() != null) {
            var r = besitzer.getGraphicsConfiguration().getBounds();
            d = new Dimension(Math.min(d.width, r.width - 60), Math.min(d.height, r.height - 50));
        }
        fenster.setPreferredFrameSize(d);
        fenster.setSize(d);
        fenster.setLocationRelativeTo(besitzer);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "abbruch.zu");
        root.getActionMap().put("abbruch.zu", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { schliesse(); }
        });
    }

    public void oeffne() {
        fenster.setVisible(true);
        fenster.toFront();
        liste.requestFocusInWindow();
        if (liste.getModel().getSize() > 0) liste.setSelectedIndex(0);
    }

    /** Probe: den Abbruch mit dieser Nummer wählen und springen, als hätte man ihn doppelt geklickt; false, wenn es ihn nicht gibt. */
    public boolean springeZu(String szenario, int nummer) {
        for (int i = 0; i < liste.getModel().getSize(); i++) {
            Zeile z = liste.getModel().getElementAt(i);
            if (z.e().nummer() == nummer && (szenario == null || z.szenario().equals(szenario))) {
                liste.setSelectedIndex(i);
                liste.ensureIndexIsVisible(i);
                sprung.zu(z);
                return true;
            }
        }
        return false;
    }

    public boolean offen() { return fenster.isDisplayable() && fenster.isVisible(); }

    public void schliesse() { fenster.dispose(); }
}
