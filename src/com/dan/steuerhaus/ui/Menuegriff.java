package com.dan.steuerhaus.ui;

import com.dan.steuerhaus.thema.Thema;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;

/**
 * Der Griff der eingeklappten Menüleiste (seit U1, Sylt Werkbuch 2, Abschnitt 5.1; F4 A): ein schmaler Streifen am oberen
 * Rand, gemalt wie der Griff eines {@link Dock}s. Der Pfeil zeigt nach unten: Ein Klick klappt die Leiste auf.
 */
public final class Menuegriff extends JComponent {
    /** Höhe des Streifens in Bildpunkten [G]; schmaler als der Griff eines Docks (12), weil er über die ganze Breite geht. */
    public static final int DICKE = 10;
    private boolean ueber;
    private final Runnable aufklappen;

    /** Klappt die Menüleiste auf (wie ein Klick auf den Griff). */
    public void aufklappen() { aufklappen.run(); }

    Menuegriff(Runnable aufklappen) {
        this.aufklappen = aufklappen;
        setPreferredSize(new Dimension(DICKE, DICKE));
        setOpaque(true);
        setToolTipText("Menüleiste aufklappen (F10) · Alt blendet sie kurz ein");
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        addMouseListener(new MouseAdapter() {
            @Override public void mouseReleased(MouseEvent e) {
                if (contains(e.getPoint())) aufklappen.run();
            }

            @Override public void mouseEntered(MouseEvent e) {
                ueber = true;
                repaint();
            }

            @Override public void mouseExited(MouseEvent e) {
                ueber = false;
                repaint();
            }
        });
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Thema t = Thema.aktuell();
        int w = getWidth(), h = getHeight();
        g.setColor(ueber ? Thema.mische(t.tief, t.linie, 0.45) : t.tief);
        g.fillRect(0, 0, w, h);
        double cx = w / 2.0, cy = h / 2.0, a = 3.0, l = 7;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(cx - l, cy - a / 2);
        p.lineTo(cx, cy + a / 2);
        p.lineTo(cx + l, cy - a / 2);
        g.setColor(ueber ? t.kurve : t.leise);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
        g.dispose();
    }
}
