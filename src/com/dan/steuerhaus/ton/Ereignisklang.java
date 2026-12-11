package com.dan.steuerhaus.ton;

import com.dan.lauf.Buehne;
import com.dan.soundscape.Hum;
import com.dan.soundscape.Soundscape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Seit S8c (Seegang Werkbuch, Datei 104, SF159 A): was in der Szene einmal klingt, mit den Stimmen aus
 * {@code com.dan.soundscape} – Brecher (dumpfer Schlag 60 → 35 Hz, Krachen, zurückfallendes Wasser), Überlauf und Bugschlag
 * (Schwall), das Typhon beim Ablegen (220 Hz, KVR), dazu die Maschinen der Schiffe in Fahrt (Zündfrequenz); seit HalligHooge K4
 * der Hufschlag der Pferdebusse je Tritt (nach dem Belag) und das Rollen ihrer Räder (bis {@link #UMKREIS_HUF} m). Ort, Laufzeit
 * (Abstand / c) und Pegel nach 1/r rechnet soundscape für ein Ohr am Auge mit der Blickrichtung (Stereo). Der Teppich aus Wind
 * und Brandung bleibt {@link Klang}; beide werden addiert.
 * <ul>
 * <li><b>Umkreis</b> [G]: Brecher, Überlauf und Bugschlag bis {@link #UMKREIS} m, das Typhon bis {@link #UMKREIS_HORN} m,
 * Maschinen bis {@link #UMKREIS_MASCHINE} m.</li>
 * <li><b>Zu Fuß</b> (seit HalligHooge FG3, Werkbuch 196, F338 A): die Tritte der Person je Schritt nach dem Boden (zehn
 * Böden, {@code soundscape.Tritte}) und, wer mit dem Rad fährt, das Rollen der Reifen ({@link #RAD_DB} dB gegen den Wagen
 * [G]) mit dem Ticken des Freilaufs, wenn nicht getreten wird.</li>
 * <li><b>Stimmen</b> (R22): je Takt höchstens {@link #STIMMEN} neue Ereignisse, die lautesten (Stärke / Abstand) gewinnen.</li>
 * <li>Raum von soundscape: x Ost, y Höhe, z Süd; Ohr mit Gierwinkel von Nord über Ost.</li>
 * </ul>
 * {@link #setze} aus dem Faden der Oberfläche, {@link #rechne} aus dem Faden des Tons.
 */
public final class Ereignisklang {
    public static final double UMKREIS = 300, UMKREIS_HORN = 3000, UMKREIS_MASCHINE = 500;
    /** Seit HalligHooge K4 (F302 A): Hufschlag und rollende Räder bis so weit (m) [G]. */
    public static final double UMKREIS_HUF = 150;
    /** Seit HalligHooge FG3: das Rollen eines Fahrrads gegen das eines Wagens (dB) [G]. */
    public static final double RAD_DB = -12;
    public static final int STIMMEN = 8;
    /** Seit Sylt 2 U10: ein Abbruch am Kliff bis so weit (m) [G]. */
    public static final double UMKREIS_ABBRUCH = 1500;
    /** Seit Seegang S10d: Schwappen, Klatschen und Glucksen bis so weit (m) [G]. */
    public static final double UMKREIS_UFER = 80;

    static boolean ufer(String art) { return art.equals("Schwappen") || art.equals("Klatschen") || art.equals("Glucksen"); }
    /** Mischung mit dem Klang [G]: ein Effektivwert von 1 in soundscape sind 104 dB; Brecher in 30 m (rund 90 dB) liegen um 0,2. */
    public static final double MISCHUNG = 1.0;

    public final Soundscape s = new Soundscape();
    private final int rate;
    private long letzte = -1;
    private final Map<Integer, Hum> maschinen = new HashMap<>();
    private float[] puffer = new float[0];
    /** Zähler für Prüfungen: Ereignisse gespielt, im Umkreis übergangen (zu viele), außerhalb. */
    public volatile int gespielt, zuViele, weit;
    /** Seit HalligHooge FG3: gespielte Tritte der Person. */
    public volatile int tritte;

    public Ereignisklang(long saat, int rate) {
        this.rate = rate;
        s.quality = rate >= 48000 ? Soundscape.Quality.ULTRA : rate >= 44100 ? Soundscape.Quality.HIGH : rate >= 32000 ? Soundscape.Quality.MEDIUM : Soundscape.Quality.LOW;
        s.seed = saat;
        s.windSpeed = 0;
        s.gustiness = 0;
        s.waveHeight = 0;
        s.surfStrength = 0;
        s.rainRate = 0;
        s.autoGain = false;
    }

    /** Takt rate der Stimmen (soundscape) – gleich dem Takt des Klangs, sonst wird nicht gemischt. */
    public boolean passt() { return s.sampleRate() == rate; }

    /** Das Ohr am Auge (UTM, m NHN, Blickrichtung in Grad von Nord); die neuen Ereignisse und die Maschinen der Bühne. */
    public void setze(Buehne b, double ost, double nord, double hoehe, double richtung) {
        s.earX = ost;
        s.earY = hoehe;
        s.earZ = -nord;
        s.earYawDeg = richtung;
        if (b == null) return;
        List<Buehne.Ton> neu = b.toene(letzte < 0 ? Math.max(0, b.tonEreignisse.letzte()) : letzte);
        if (!neu.isEmpty()) letzte = neu.get(neu.size() - 1).nr();
        else if (letzte < 0) letzte = b.tonEreignisse.letzte();
        waehle(neu, ost, nord, hoehe);
        maschinen(b, ost, nord);
        rollen(b, ost, nord);
        fahrrad(b);
    }

    private com.dan.soundscape.Roll rad;
    private static final String[] BOEDEN = Buehne.trittBoeden();

    /** Seit HalligHooge FG3 (F338 A): das Fahrrad der Person ({@code Buehne.gangRadTon}). */
    private void fahrrad(Buehne b) {
        double[] r = b.gangRadTon();
        if (r == null) {
            if (rad != null) {
                s.rolls.remove(rad);
                rad = null;
            }
            return;
        }
        if (rad == null) {
            rad = new com.dan.soundscape.Roll("Fahrrad", 0, 0, 0);
            rad.gainDb = RAD_DB;
            s.rolls.add(rad);
        }
        rad.x = r[0];
        rad.y = r[2];
        rad.z = -r[1];
        rad.speed = r[3];
        rad.belag = (int) r[4];
        rad.freilauf = r[5] > 0.5;
    }

    /** Für Prüfungen: Rollt das Fahrrad, tickt sein Freilauf? */
    public boolean radRollt() { return rad != null; }

    public boolean radFreilauf() { return rad != null && rad.freilauf; }

    private final Map<Integer, com.dan.soundscape.Roll> raeder = new HashMap<>();

    /** Seit HalligHooge K4 (F302 A): die rollenden Wagen der Pferdebusse im Umkreis ({@code Buehne.rollen}). */
    private void rollen(Buehne b, double ost, double nord) {
        double[] r = b.rollen();
        java.util.Set<Integer> da = new java.util.HashSet<>();
        for (int i = 0; i + 5 < r.length; i += 6) {
            int nr = (int) r[i + 5];
            if (Math.hypot(r[i] - ost, r[i + 1] - nord) > UMKREIS_HUF) continue;
            da.add(nr);
            com.dan.soundscape.Roll ro = raeder.computeIfAbsent(nr, k -> {
                com.dan.soundscape.Roll x = new com.dan.soundscape.Roll("Pferdebus " + (k + 1), 0, 0, 0);
                s.rolls.add(x);
                return x;
            });
            ro.x = r[i];
            ro.y = r[i + 2];
            ro.z = -r[i + 1];
            ro.speed = r[i + 3];
            ro.belag = (int) r[i + 4];
        }
        raeder.entrySet().removeIf(e -> {
            if (da.contains(e.getKey())) return false;
            s.rolls.remove(e.getValue());
            return true;
        });
    }

    /** Für {@code TonCheck}: wie {@link #setze} mit einer Liste neuer Ereignisse statt der Bühne (ohne Maschinen). */
    public void setzeFuerPruefung(List<Buehne.Ton> neu, double ost, double nord, double hoehe) { waehle(neu, ost, nord, hoehe); }

    /** Im Umkreis die lautesten {@link #STIMMEN} (Stärke / Abstand) spielen. */
    private void waehle(List<Buehne.Ton> neu, double ost, double nord, double hoehe) {
        List<Buehne.Ton> nah = new ArrayList<>();
        for (Buehne.Ton t : neu) {
            double d = Math.sqrt(Math.pow(t.ost() - ost, 2) + Math.pow(t.nord() - nord, 2) + Math.pow(t.hoehe() - hoehe, 2));
            if (d <= (t.art().equals("Typhon") ? UMKREIS_HORN : t.art().equals("Abbruch") ? UMKREIS_ABBRUCH : t.art().startsWith("Huf") ? UMKREIS_HUF : ufer(t.art()) ? UMKREIS_UFER : UMKREIS)) nah.add(t);
            else weit++;
        }
        nah.sort(Comparator.comparingDouble((Buehne.Ton t) -> -t.staerke() / Math.max(1, Math.hypot(t.ost() - ost, t.nord() - nord))));
        for (int i = 0; i < nah.size(); i++) {
            if (i >= STIMMEN) { zuViele++; continue; }
            spiele(nah.get(i));
        }
    }

    /** Die Maschinen der Schiffe in Fahrt im Umkreis als Brummen. */
    private void maschinen(Buehne b, double ost, double nord) {
        double[] m = b.maschinen();
        java.util.Set<Integer> da = new java.util.HashSet<>();
        for (int i = 0; i + 5 < m.length; i += 6) {
            int nr = (int) m[i + 5];
            double d = Math.hypot(m[i] - ost, m[i + 1] - nord);
            if (d > UMKREIS_MASCHINE) continue;
            da.add(nr);
            Hum h = maschinen.computeIfAbsent(nr, k -> {
                Hum x = new Hum("Maschine " + k, 0, 0, 0);
                s.hums.add(x);
                return x;
            });
            h.x = m[i];
            h.y = m[i + 2];
            h.z = -m[i + 1];
            double laenge = m[i + 3];
            // Zündfrequenz nach der Größe [G]: Kutter (bis 25 m) 1200/min, 6 Zylinder; Fähre (bis 60 m) 750/min, 6; größer 600/min, 8
            h.firingHz = laenge < 25 ? Hum.firing(1200, 6) : laenge < 60 ? Hum.firing(750, 6) : Hum.firing(600, 8);
            h.levelDb = 100 + 12 * Math.min(1, m[i + 4]);
        }
        maschinen.entrySet().removeIf(e -> {
            if (da.contains(e.getKey())) return false;
            s.hums.remove(e.getValue());
            return true;
        });
    }

    /** Ein Ereignis an soundscape (Stärke 0 … 1); öffentlich für {@code TonCheck}. */
    public void spiele(Buehne.Ton t) {
        double x = t.ost(), y = t.hoehe(), z = -t.nord();
        switch (t.art()) {
            case "Brecher" -> s.event(Soundscape.Kind.BRECHER, x, y, z, t.staerke());
            case "Überlauf" -> s.event(Soundscape.Kind.SCHWALL, x, y, z, t.staerke());
            case "Bugschlag" -> s.event(Soundscape.Kind.SCHWALL, x, y, z, 0.5 * t.staerke());
            case "Typhon" -> s.event(Soundscape.Kind.TYFON, x, y, z, t.staerke());
            // seit Sylt 2 U10: ein Abbruch am Kliff (lauf.Kliffspiel; Stärke = Volumen / 1 000 m³) mit der Stimme aus v1.0
            // (soundscape.Coast: die Grasnarbe reißt, der Block rutscht und schlägt auf, es rieselt nach)
            case "Abbruch" -> s.event(Soundscape.Kind.ABBRUCH, x, y, z, Math.min(1, 0.3 + t.staerke()), 1000 * t.staerke());
            // seit Seegang S10d (Werkbuch 122, SF204 A): der Ton am Ufer aus dem Uferband (lauf.Uferton); Schwappen mit der
            // Auflaufhöhe (Stärke 1 = 0,6 m) als Schwall mit Rücklauf
            case "Schwappen" -> s.event(Soundscape.Kind.SCHWALL, x, y, z, Math.max(0.15, t.staerke()), Math.max(0.03, 0.6 * t.staerke()));
            case "Klatschen" -> s.event(Soundscape.Kind.KLATSCHEN, x, y, z, t.staerke());
            case "Glucksen" -> s.event(Soundscape.Kind.GLUCKSEN, x, y, z, t.staerke());
            // seit HalligHooge K4 (F302 A): Hufschlag je Tritt, der Belag steht in der Art
            case "Huf Asphalt" -> s.event(Soundscape.Kind.HUF, x, y, z, t.staerke(), 0);
            case "Huf Pflaster" -> s.event(Soundscape.Kind.HUF, x, y, z, t.staerke(), 1);
            case "Huf weich" -> s.event(Soundscape.Kind.HUF, x, y, z, t.staerke(), 2);
            default -> {
                // seit HalligHooge FG3 (F338 A): der Tritt der Person, der Boden steht in der Art
                int bo = t.art().startsWith(Buehne.TRITT + " ") ? java.util.Arrays.asList(BOEDEN).indexOf(t.art().substring(Buehne.TRITT.length() + 1)) : -1;
                if (bo < 0) return;
                s.event(Soundscape.Kind.TRITT, x, y, z, t.staerke(), bo);
                tritte++;
            }
        }
        gespielt++;
    }

    /** Rechnet n Abtastwerte und zählt sie zu links und rechts ab {@code ab} dazu. */
    public void rechne(float[] links, float[] rechts, int ab, int n) {
        if (!passt()) return;
        if (puffer.length < 2 * n) puffer = new float[2 * n];
        s.render(puffer, n);
        for (int i = 0; i < n; i++) {
            links[ab + i] += (float) (MISCHUNG * puffer[2 * i]);
            rechts[ab + i] += (float) (MISCHUNG * puffer[2 * i + 1]);
        }
    }
}
