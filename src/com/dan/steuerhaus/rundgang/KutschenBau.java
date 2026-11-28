package com.dan.steuerhaus.rundgang;

import com.dan.aufbereitung.Osm;
import com.dan.aufbereitung.Wegenetz;
import com.dan.lauf.Szenen;
import com.dan.steuerhaus.Manifest;
import com.dan.steuerhaus.atlas.Atlas;
import com.dan.steuerhaus.buehne.Orte;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rechnet die Strecken der Pferdebusse (K3, Werkbuch HalligHooge 181, F294 A, F299 A; Aufruf {@code --kutschen}, wie
 * {@code --wege}): über die fahrbaren Wege aus OSM ({@code kutschen.wege}) von der Remise am Kutscherhaus zum Anleger
 * (Anfahrt), die Runde vom Anleger über die Warften ({@code kutschen.runde}) zurück zum Anleger, und vom Anleger zur
 * Remise (Heimfahrt). Geschrieben wird {@code kutschen.datei} (etwa {@code src/szenen/Hooge.kutschen}); die App liest nur
 * diese Datei.
 * <ul>
 * <li><b>Stichwege:</b> Führt der Weg zu einer Warft in einen Stich hinein und denselben Weg zurück, fährt der Bus an einer
 * Warft ohne Halt am Abzweig vorbei; an einer Warft mit Halt fährt er bis ans Ende, wenn der Stich länger als
 * {@link #STICH_MIN} m ist, sonst hält er am Abzweig.</li>
 * <li><b>Wenden:</b> Wo der Weg umkehrt (Knick über {@link #KEHRE} Grad), wendet der Bus in einer Wendeschleife (einer
 * „Birne“ aus drei Bögen vom Halbmesser {@code kutschen.wende}: 60° rechts, 300° links, 60° rechts) [G]. Sie darf kein Haus
 * aus OSM näher als {@link #HAUS_ABSTAND} m berühren und nicht ins Wasser (Boden unter {@link #BODEN_MIN} m NHN) reichen; sonst
 * rückt sie den Stich zurück, in Schritten von {@link #RUECK} m, bis höchstens {@link #RUECK_MAX} m, dann mit kleinerem Halbmesser.</li>
 * </ul>
 * Geschrieben werden die Achsen der Wege; die App versetzt sie um 1,2 m nach rechts (Hin und Zurück nebeneinander) und
 * rundet die Ecken aus (physics.gespann.Fahrweg).
 */
public final class KutschenBau {
    /** Kürzester Stich, in den ein Bus mit Halt hineinfährt (m) [G]. */
    public static final double STICH_MIN = 20;
    /** Ab diesem Knick (Grad) kehrt der Weg um [G]. */
    public static final double KEHRE = 150;
    /** Abstand der Schleife zu Häusern (m), Boden mindestens (m NHN), Rückschritt und größter Rückweg (m) [G]. */
    public static final double HAUS_ABSTAND = 3.0, BODEN_MIN = 1.0, RUECK = 4, RUECK_MAX = 60;
    /** Fahrbare Wege, wenn das Manifest keine nennt [G]. */
    public static final String WEGE = "tertiary unclassified service track residential living_street";
    /** Glätten der Achse (Douglas–Peucker, m) [G]. */
    public static final double GLATT = 0.3;

    private KutschenBau() { }

    /** Eine Warft der Runde: Name, Ort, Halt (s; 0: vorbei). */
    public record Ziel(String name, double ost, double nord, double halt) { }

    /** Ein Halt auf einer Strecke: Name, Ort auf der Achse, Dauer (s). */
    public record Halt(String name, double ost, double nord, double dauer) { }

    /** Eine Strecke: Achse {x0, y0, …}, Halte, Länge (m), Anteil auf fahrbaren Wegen, Wendeschleifen, Meldungen. */
    public record Strecke(String name, double[] achse, List<Halt> halte, double laenge, double aufWegen, int schleifen, List<String> meldungen,
                          double[] wende, double wendeR) {
        /** Seit K4: Wechsel des Belags längs der Achse {Bogenlänge (m), Belag, …}. */
        public double[] belag(List<Osm.Weg> wege) { return belaege(achse, wege); }
    }

    /** Rechnet die Strecken und schreibt die Datei; gibt die Zahl der Strecken zurück (3 oder 0). */
    public static int erzeugen(Manifest m, Szenen szenen) throws Exception {
        long n0 = System.nanoTime();
        String ziel = m.text("kutschen.datei", "");
        if (ziel.isEmpty()) {
            System.out.println("Kutschen: kein kutschen.datei im Manifest");
            return 0;
        }
        File gebiet = szenen.gebiet();
        String op = m.text("kutschen.osm", m.text("rundgang.osm", ""));
        File osmDatei = !op.isEmpty() ? m.relativ(op) : new File(new File(new File(gebiet.getParentFile(), "vektor"), "osm_szene"), "osm_szene.json");
        double[] r = Atlas.zahlenAus(m.text("atlas.karte", m.text("minikarte", "")));
        if (r == null || r.length < 4) throw new IllegalArgumentException("Kutschen: atlas.karte (oder minikarte) fehlt im Manifest");
        if (!osmDatei.isFile()) {
            System.out.println("Kutschen: FEHLT  OSM " + osmDatei + " – ohne Wege keine Strecken");
            return 0;
        }
        Set<String> arten = new HashSet<>(Arrays.asList(m.text("kutschen.wege", WEGE).strip().split("[,\\s]+")));
        Osm osm = Osm.lies(Integer.parseInt(m.text("rundgang.utm", "32").strip()), osmDatei.toPath());
        Wegenetz netz = Wegenetz.aus(osm, r, gebiet, arten);
        System.out.printf(Locale.GERMAN, "Kutschen: Netz aus %s: %d fahrbare Wege (%s), %d Knoten; Gelände %s (%.1f s)%n", osmDatei.getName(), netz.wege,
                String.join(" ", arten), netz.knoten, netz.mitGelaende() ? "da" : "FEHLT", (System.nanoTime() - n0) / 1e9);
        List<double[][]> haeuser = haeuser(osm, r);
        String[] meldung = new String[1];
        List<Orte.Ort> orte = Orte.lies(m, gebiet, meldung);
        System.out.println("Kutschen: " + meldung[0] + "; " + haeuser.size() + " Häuser aus OSM");
        double[] anleger = ort(orte, m.text("kutschen.anleger", "Anleger"));
        double[] remise = zahlenOderOrt(orte, m.text("kutschen.remise", ""));
        List<Ziel> runde = new ArrayList<>();
        for (String t : m.text("kutschen.runde", "").split(";")) {
            String[] w = t.strip().split("\\s+");
            if (t.isBlank()) continue;
            double halt = 0;
            String name = t.strip();
            if (w.length > 1 && w[w.length - 1].matches("[0-9.]+")) {
                halt = 60 * Double.parseDouble(w[w.length - 1]);
                name = t.strip().substring(0, t.strip().lastIndexOf(' ')).strip();
            }
            double[] o = ort(orte, name);
            runde.add(new Ziel(name, o[0], o[1], halt));
        }
        double rw = Double.parseDouble(m.text("kutschen.wende", "6").strip());
        Bau bau = new Bau(netz, haeuser, rw);
        bau.wege = fahrbar(osm, r, arten);                                  // seit K4: der Belag
        List<Strecke> st = bau.alle(remise, anleger, runde);
        String text = text(st, osmDatei, arten, anleger, remise, bau.wege);
        File aus = m.relativ(ziel);
        Files.writeString(aus.toPath(), text, StandardCharsets.UTF_8);
        for (Strecke s : st) {
            System.out.printf(Locale.GERMAN, "  %-10s %7.1f m, %5.1f %% auf Wegen, %d Halte, %d Wendeschleifen%n", s.name(), s.laenge(), 100 * s.aufWegen(), s.halte().size(), s.schleifen());
            for (String x : s.meldungen()) System.out.println("    " + x);
        }
        System.out.printf(Locale.GERMAN, "Kutschen: %s in %.1f s%n", aus, (System.nanoTime() - n0) / 1e9);
        return st.size();
    }

    static double[] ort(List<Orte.Ort> orte, String name) {
        for (Orte.Ort o : orte) if (o.name().equals(name)) return new double[] {o.ost(), o.nord()};
        for (Orte.Ort o : orte) if (o.name().equalsIgnoreCase(name)) return new double[] {o.ost(), o.nord()};
        for (Orte.Ort o : orte) if (o.name().toLowerCase(Locale.GERMAN).startsWith(name.toLowerCase(Locale.GERMAN))) return new double[] {o.ost(), o.nord()};
        throw new IllegalArgumentException("Kutschen: Ort „" + name + "“ steht nicht in den Ortsnamen");
    }

    static double[] zahlenOderOrt(List<Orte.Ort> orte, String t) {
        String[] w = t.strip().split("\\s+");
        if (w.length >= 2 && w[0].matches("[0-9.]+") && w[1].matches("[0-9.]+")) return new double[] {Double.parseDouble(w[0]), Double.parseDouble(w[1])};
        return ort(orte, t.strip());
    }

    /** Die Häuser aus OSM ({@code building=*}) im Rechteck: äußere Ringe {Ost[], Nord[]}. */
    static List<double[][]> haeuser(Osm osm, double[] r) {
        List<double[][]> l = new ArrayList<>();
        for (Osm.Flaeche f : osm.flaechen) {
            if (!f.tags().containsKey("building")) continue;
            double[] g = f.grenzen();
            if (g[2] < r[0] || g[0] > r[2] || g[3] < r[1] || g[1] > r[3]) continue;
            l.addAll(f.ringe());
        }
        for (Osm.Weg w : osm.wege) {
            if (!w.tags().containsKey("building") || !w.geschlossen()) continue;
            l.add(new double[][] {w.ost(), w.nord()});
        }
        return l;
    }

    // ------------------------------------------------------------------ seit K4: Belag

    /** Beläge (wie {@code soundscape.Hufe}): Asphalt (auch Beton), Pflaster (Klinker, Betonstein), weich (Schotter, Erde, Gras). */
    public static final int ASPHALT = 0, PFLASTER = 1, WEICH = 2;
    /** So weit (m) darf der nächste Weg von einem Stück der Achse liegen; sonst (Wendeschleife) gilt der Belag davor [G]. */
    public static final double BELAG_ABSTAND = 6;

    /** Die fahrbaren Wege aus OSM im Rechteck. */
    static List<Osm.Weg> fahrbar(Osm osm, double[] r, Set<String> arten) {
        List<Osm.Weg> l = new ArrayList<>();
        for (Osm.Weg w : osm.wege) {
            String h = w.tags().get("highway");
            if (h == null || !arten.contains(h) || w.ost().length < 2) continue;
            boolean drin = false;
            for (int i = 0; i < w.ost().length && !drin; i++) drin = w.ost()[i] >= r[0] && w.ost()[i] <= r[2] && w.nord()[i] >= r[1] && w.nord()[i] <= r[3];
            if (drin) l.add(w);
        }
        return l;
    }

    /**
     * Der Belag eines Wegs aus OSM ({@code surface}): asphalt, concrete… → Asphalt; paved, paving_stones, sett, bricks… →
     * Pflaster; unpaved, gravel, compacted, grass… → weich. Ohne Angabe [G]: tertiary, unclassified, residential → Asphalt;
     * service, track, living_street → Pflaster (auf den Warften liegt Klinker, die Gestalt zeigt ihn).
     */
    public static int belag(Map<String, String> tags) {
        String su = tags.getOrDefault("surface", "").toLowerCase(Locale.ROOT);
        if (su.startsWith("asphalt") || su.startsWith("concrete") || su.equals("chipseal") || su.equals("metal")) return ASPHALT;
        if (su.equals("paved") || su.equals("paving_stones") || su.equals("sett") || su.contains("cobblestone") || su.startsWith("brick") || su.equals("clinker")
                || su.equals("grass_paver")) return PFLASTER;
        if (!su.isEmpty()) return WEICH;
        String h = tags.getOrDefault("highway", "");
        return h.equals("tertiary") || h.equals("unclassified") || h.equals("residential") ? ASPHALT : PFLASTER;
    }

    /** Der Belag längs der Achse {x0, y0, …}: Wechsel {Bogenlänge (m), Belag, …}. */
    static double[] belaege(double[] a, List<Osm.Weg> wege) {
        List<double[]> l = new ArrayList<>();
        int vor = -1;
        double s = 0;
        for (int i = 0; i + 2 < a.length; i += 2) {
            double mx = 0.5 * (a[i] + a[i + 2]), my = 0.5 * (a[i + 1] + a[i + 3]);
            int b = -1;
            double bd = BELAG_ABSTAND;
            for (Osm.Weg w : wege)
                for (int j = 0; j + 1 < w.ost().length; j++) {
                    double d = strecke(new double[] {w.ost()[j], w.nord()[j]}, new double[] {w.ost()[j + 1], w.nord()[j + 1]}, new double[] {mx, my});
                    if (d < bd) { bd = d; b = belag(w.tags()); }
                }
            if (b < 0) b = vor < 0 ? ASPHALT : vor;
            if (b != vor) l.add(new double[] {s, b});
            vor = b;
            s += Math.hypot(a[i + 2] - a[i], a[i + 3] - a[i + 1]);
        }
        double[] r = new double[2 * l.size()];
        for (int i = 0; i < l.size(); i++) { r[2 * i] = l.get(i)[0]; r[2 * i + 1] = l.get(i)[1]; }
        return r;
    }

    /** Die Rechnung einer Strecke (für die Prüfung auch ohne Manifest). */
    public static final class Bau {
        final Wegenetz netz;
        final List<double[][]> haeuser;
        /** Seit K4: die fahrbaren Wege aus OSM für den Belag (leer: alles Asphalt). */
        public List<Osm.Weg> wege = List.of();
        final double rw;

        public Bau(Wegenetz netz, List<double[][]> haeuser, double halbmesser) {
            this.netz = netz;
            this.haeuser = haeuser;
            this.rw = halbmesser;
        }

        /**
         * Die drei Strecken; sie treffen sich am Kutschenplatz (wo die Runde vor dem Anleger wendet): Anfahrt bis dort und
         * durch dieselbe Schleife, Runde und Heimfahrt ab dort.
         */
        public List<Strecke> alle(double[] remise, double[] anleger, List<Ziel> runde) {
            Strecke ru = strecke("runde", anleger, runde, anleger, true);
            double[] platz = ru.wende();
            if (platz == null) throw new IllegalArgumentException("Kutschen: die Runde wendet nicht am Anleger");
            ru = abAn(ru, platz);
            Strecke an = strecke("anfahrt", remise, List.of(), anleger, false);
            an = bisAn(an, platz, ru.wendeR());
            Strecke he = strecke("heimfahrt", anleger, List.of(), remise, false);
            he = abAn(he, platz);
            return List.of(an, ru, he);
        }

        /** Die Strecke ab dem Punkt nächst p (unter den ersten RUECK_MAX + 20 m). */
        Strecke abAn(Strecke s, double[] p) {
            double[] a = s.achse();
            double[] t = naechst(a, p, 0, RUECK_MAX + 20);
            List<double[]> l = new ArrayList<>();
            l.add(new double[] {t[1], t[2]});
            double si = 0;
            for (int i = 0; i + 2 < a.length; i += 2) {
                double d = Math.hypot(a[i + 2] - a[i], a[i + 3] - a[i + 1]);
                if (si + d > t[0] + 1e-6) l.add(new double[] {a[i + 2], a[i + 3]});
                si += d;
            }
            List<String> m = new ArrayList<>(s.meldungen());
            m.add(String.format(Locale.GERMAN, "Anfang am Kutschenplatz (%.1f m vom Platz, %.0f m gekürzt)", t[3], t[0]));
            return neu(s, l, m, s.wende(), s.wendeR(), s.schleifen());
        }

        /** Die Strecke bis zum Punkt nächst p (unter den letzten RUECK_MAX + 20 m), dann durch die Schleife vom Halbmesser r. */
        Strecke bisAn(Strecke s, double[] p, double r) {
            double[] a = s.achse();
            double lang = 0;
            for (int i = 0; i + 2 < a.length; i += 2) lang += Math.hypot(a[i + 2] - a[i], a[i + 3] - a[i + 1]);
            double[] t = naechst(a, p, Math.max(0, lang - RUECK_MAX - 20), lang);
            List<double[]> l = new ArrayList<>();
            double si = 0;
            l.add(new double[] {a[0], a[1]});
            for (int i = 0; i + 2 < a.length; i += 2) {
                double d = Math.hypot(a[i + 2] - a[i], a[i + 3] - a[i + 1]);
                if (si + d < t[0] - 1e-6) l.add(new double[] {a[i + 2], a[i + 3]});
                si += d;
            }
            double[] e = {t[1], t[2]};
            l.add(e);
            double[] dir = richtung(l, e);
            double[] b = birne(e[0], e[1], dir[0], dir[1], r);
            for (int j = 2; j < b.length; j += 2) l.add(new double[] {b[j], b[j + 1]});
            List<String> m = new ArrayList<>(s.meldungen());
            m.add(String.format(Locale.GERMAN, "Ende am Kutschenplatz (%.1f m vom Platz) und durch die Schleife (%s)", t[3], passt(b) ? "frei" : "FEHLT  berührt Haus oder Wasser"));
            return neu(s, l, m, e, r, s.schleifen() + 1);
        }

        private Strecke neu(Strecke s, List<double[]> l, List<String> m, double[] wende, double r, int schleifen) {
            double[] ac = new double[2 * l.size()];
            double lang = 0;
            for (int i = 0; i < l.size(); i++) {
                ac[2 * i] = l.get(i)[0];
                ac[2 * i + 1] = l.get(i)[1];
                if (i > 0) lang += dist(l.get(i), l.get(i - 1));
            }
            return new Strecke(s.name(), ac, s.halte(), lang, s.aufWegen(), schleifen, m, wende, r);
        }

        /**
         * Von a über die Ziele nach b; wendeEnde: am Ende wenden, damit der Bus wieder hinaus schaut (Anleger). Die Strecke
         * beginnt und endet an den Knoten des Netzes nächst a und b.
         */
        public Strecke strecke(String name, double[] a, List<Ziel> ziele, double[] b, boolean wendeEnde) {
            List<String> meld = new ArrayList<>();
            List<double[]> p = new ArrayList<>();
            List<Integer> marke = new ArrayList<>();          // Index des Ziels je Punkt, -1 sonst
            double[] von = a;
            double aufWegen = 0, gesamt = 0;
            List<double[]> stationen = new ArrayList<>();
            for (Ziel z : ziele) stationen.add(new double[] {z.ost(), z.nord()});
            stationen.add(b);
            for (int k = 0; k < stationen.size(); k++) {
                double[] nach = stationen.get(k);
                Wegenetz.Strecke s = netz.wegAufNetz(von[0], von[1], nach[0], nach[1]);
                if (s == null) throw new IllegalArgumentException("Kutschen: kein fahrbarer Weg " + Arrays.toString(von) + " → " + Arrays.toString(nach));
                aufWegen += s.aufWegen();
                gesamt += s.laenge();
                for (int i = p.isEmpty() ? 0 : 1; i < s.ost().length; i++) {
                    p.add(new double[] {s.ost()[i], s.nord()[i]});
                    marke.add(-1);
                }
                if (k < ziele.size()) marke.set(marke.size() - 1, k);
                von = nach;
            }
            double[] start = p.get(0), ende = p.get(p.size() - 1);
            meld.add(String.format(Locale.GERMAN, "Anfang am Knoten %.1f m vom Ort, Ende %.1f m vom Ort", Math.hypot(start[0] - a[0], start[1] - a[1]), Math.hypot(ende[0] - b[0], ende[1] - b[1])));
            // Stiche an den Zielen
            List<Halt> halte = new ArrayList<>();
            List<Integer> kehrenHalt = new ArrayList<>();       // Punkte, an denen vor der Schleife gehalten wird
            for (int i = 1; i < p.size() - 1; i++) {
                int z = marke.get(i);
                if (z < 0) continue;
                Ziel zi = ziele.get(z);
                int k = stich(p, i);
                double lang = 0;
                for (int j = 0; j < k; j++) lang += dist(p.get(i - j), p.get(i - j - 1));
                if (k > 0 && (zi.halt() <= 0 || lang < STICH_MIN)) {
                    for (int j = 0; j < 2 * k; j++) { p.remove(i - k + 1); marke.remove(i - k + 1); }
                    i -= k;
                    marke.set(i, z);
                    meld.add(String.format(Locale.GERMAN, "%s: Stich %.0f m %s", zi.name(), lang, zi.halt() > 0 ? "zu kurz, Halt am Abzweig" : "ausgelassen (ohne Halt)"));
                }
                if (zi.halt() > 0) {
                    if (k > 0 && lang >= STICH_MIN) kehrenHalt.add(i);
                    else halte.add(new Halt(zi.name(), p.get(i)[0], p.get(i)[1], zi.halt()));
                    double d = Math.hypot(p.get(i)[0] - zi.ost(), p.get(i)[1] - zi.nord());
                    meld.add(String.format(Locale.GERMAN, "%s: Halt %.0f m vom Ort%s", zi.name(), d, k > 0 && lang >= STICH_MIN ? String.format(Locale.GERMAN, ", am Ende des Stichs (%.0f m)", lang) : ""));
                }
            }
            // glätten (Marken der Halte bleiben)
            Set<Integer> fest = new HashSet<>(kehrenHalt);
            for (int i = 0; i < marke.size(); i++) if (marke.get(i) >= 0) fest.add(i);
            int[] alt = glaetten(p, fest);
            List<double[]> q = new ArrayList<>();
            List<Integer> kehrenQ = new ArrayList<>();
            for (int i = 0; i < alt.length; i++) {
                q.add(p.get(alt[i]));
                if (kehrenHalt.contains(alt[i])) kehrenQ.add(i);
            }
            // Wendeschleifen an allen Kehren (dazu am Ende, wenn verlangt)
            List<double[]> aus = new ArrayList<>();
            aus.add(q.get(0));
            int schleifen = 0;
            double[] endeWende = null;
            double endeR = rw;
            for (int i = 1; i < q.size(); i++) {
                boolean letzt = i == q.size() - 1;
                double[] pv = q.get(i - 1), pi = q.get(i);
                boolean kehre;
                if (letzt) kehre = wendeEnde;
                else kehre = knick(pv, pi, q.get(i + 1)) > KEHRE;
                aus.add(pi);
                if (!kehre) continue;
                // Stich zurück: wie weit liegen Hin und Zurück aufeinander? (am Ende: der ganze Weg davor)
                double frei = letzt ? laenge(aus) : dist(q.get(i - 1), q.get(i + 1)) < 0.05 ? rueckFrei(q, i) : 0;
                double[] sch = null;
                double rueck = 0, r = rw;
                done:
                for (double rr : new double[] {rw, 0.8 * rw, 0.65 * rw})
                    for (rueck = 0; rueck <= Math.min(RUECK_MAX, frei - 0.5); rueck += RUECK) {
                        double[] e = zurueck(aus, rueck);
                        double[] dir = richtungVor(aus, rueck);
                        double[] s = birne(e[0], e[1], dir[0], dir[1], rr);
                        if (passt(s)) { sch = s; r = rr; break done; }
                    }
                boolean halt = kehrenQ.contains(i);
                if (sch == null) {                                       // kein Platz: die kleinste Schleife am Ende, mit Meldung
                    meld.add(String.format(Locale.GERMAN, "FEHLT  Wendeschleife bei %.0f %.0f: kein freier Platz – Halbmesser %.1f m am Ende", pi[0], pi[1], 0.65 * rw));
                    double[] dir = richtungVor(aus, 0);
                    sch = birne(pi[0], pi[1], dir[0], dir[1], 0.65 * rw);
                    rueck = 0;
                    r = 0.65 * rw;
                }
                schleifen++;
                double[] e = zurueck(aus, rueck);
                kuerzen(aus, rueck);
                if (halt) halte.add(new Halt(name(true, ziele, pi), e[0], e[1], dauer(ziele, pi)));
                for (int j = 2; j < sch.length; j += 2) aus.add(new double[] {sch[j], sch[j + 1]});
                // auf dem Rückweg das Stück bis e überspringen
                if (!letzt && rueck > 0) {
                    double weg = 0;
                    int j = i;
                    while (j + 1 < q.size() && weg + dist(q.get(j), q.get(j + 1)) <= rueck + 1e-6) { weg += dist(q.get(j), q.get(j + 1)); j++; }
                    i = j;
                    double rest = rueck - weg;
                    if (rest > 1e-6 && j + 1 < q.size()) {
                        double[] u = q.get(j), w = q.get(j + 1);
                        double l = dist(u, w);
                        q.set(j, new double[] {u[0] + (w[0] - u[0]) * rest / l, u[1] + (w[1] - u[1]) * rest / l});
                    }
                    i = j;
                }
                if (letzt) { endeWende = e; endeR = r; }
                meld.add(String.format(Locale.GERMAN, "Wendeschleife bei %.0f %.0f, Halbmesser %.1f m%s", e[0], e[1], r, rueck > 0 ? String.format(Locale.GERMAN, ", %.0f m vor dem Ende", rueck) : ""));
            }
            double[] ac = new double[2 * aus.size()];
            double lang = 0;
            for (int i = 0; i < aus.size(); i++) {
                ac[2 * i] = aus.get(i)[0];
                ac[2 * i + 1] = aus.get(i)[1];
                if (i > 0) lang += dist(aus.get(i), aus.get(i - 1));
            }
            // Halte in der Folge der Strecke
            halte.sort(java.util.Comparator.comparingDouble(h -> naechst(ac, new double[] {h.ost(), h.nord()}, 0, Double.MAX_VALUE)[0]));
            return new Strecke(name, ac, halte, lang, gesamt > 0 ? Math.min(1, aufWegen / gesamt) : 0, schleifen, meld, endeWende, endeR);
        }

        private String name(boolean halt, List<Ziel> ziele, double[] p) {
            Ziel best = null;
            double bd = Double.MAX_VALUE;
            for (Ziel z : ziele) if (z.halt() > 0) { double d = Math.hypot(z.ost() - p[0], z.nord() - p[1]); if (d < bd) { bd = d; best = z; } }
            return best != null ? best.name() : "Halt";
        }

        private double dauer(List<Ziel> ziele, double[] p) {
            Ziel best = null;
            double bd = Double.MAX_VALUE;
            for (Ziel z : ziele) if (z.halt() > 0) { double d = Math.hypot(z.ost() - p[0], z.nord() - p[1]); if (d < bd) { bd = d; best = z; } }
            return best != null ? best.halt() : 0;
        }

        /** Passt die Schleife (Punkte {x0, y0, …}): kein Haus näher als HAUS_ABSTAND, Boden über BODEN_MIN. */
        boolean passt(double[] s) {
            for (int j = 0; j < s.length; j += 2) {
                double x = s[j], y = s[j + 1];
                double b = netz.boden(x, y);
                if (!Double.isNaN(b) && b < BODEN_MIN) return false;
                for (double[][] h : haeuser) if (abstand(h, x, y) < HAUS_ABSTAND) return false;
            }
            return true;
        }
    }

    /** Länge eines Zugs (m). */
    static double laenge(List<double[]> a) {
        double l = 0;
        for (int i = 1; i < a.size(); i++) l += dist(a.get(i), a.get(i - 1));
        return l;
    }

    /** Die Stelle auf dem Zug {x0, y0, …} zwischen von und bis (m) nächst p: {Bogenlänge, Ost, Nord, Abstand}. */
    static double[] naechst(double[] a, double[] p, double von, double bis) {
        double best = Double.MAX_VALUE, sb = 0, bx = a[0], by = a[1], si = 0;
        for (int i = 0; i + 2 < a.length; i += 2) {
            double dx = a[i + 2] - a[i], dy = a[i + 3] - a[i + 1], l = Math.hypot(dx, dy);
            if (si + l >= von && si <= bis && l > 0) {
                double u = Math.max(0, Math.min(1, ((p[0] - a[i]) * dx + (p[1] - a[i + 1]) * dy) / (l * l)));
                double sx = si + u * l;
                if (sx >= von - 1e-9 && sx <= bis + 1e-9) {
                    double x = a[i] + u * dx, y = a[i + 1] + u * dy, d = Math.hypot(x - p[0], y - p[1]);
                    if (d < best) { best = d; sb = sx; bx = x; by = y; }
                }
            }
            si += l;
        }
        return new double[] {sb, bx, by, best};
    }

    /** Wie viele Schritte um i liegen Hin und Zurück aufeinander (p[i-j] = p[i+j])? */
    static int stich(List<double[]> p, int i) {
        int k = 0;
        while (i - k - 1 >= 0 && i + k + 1 < p.size() && dist(p.get(i - k - 1), p.get(i + k + 1)) < 0.05) k++;
        return k;
    }

    /** Länge, auf der der Weg vor einer Kehre bei i zurückläuft (m). */
    static double rueckFrei(List<double[]> q, int i) {
        double l = 0;
        int k = 1;
        while (i - k >= 0 && i + k < q.size() && dist(q.get(i - k), q.get(i + k)) < 0.05) { l += dist(q.get(i - k), q.get(i - k + 1)); k++; }
        return Math.max(l, Math.min(dist(q.get(i - 1), q.get(i)), dist(q.get(i), q.get(i + 1))));
    }

    /** Der Punkt d m vor dem Ende des Zugs. */
    static double[] zurueck(List<double[]> a, double d) {
        int i = a.size() - 1;
        while (i > 0 && d > dist(a.get(i), a.get(i - 1))) { d -= dist(a.get(i), a.get(i - 1)); i--; }
        if (i == 0) return a.get(0);
        double[] u = a.get(i), w = a.get(i - 1);
        double l = dist(u, w);
        return new double[] {u[0] + (w[0] - u[0]) * d / l, u[1] + (w[1] - u[1]) * d / l};
    }

    /** Kürzt den Zug um d m (der neue letzte Punkt ist {@link #zurueck}). */
    static void kuerzen(List<double[]> a, double d) {
        if (d <= 0) return;
        double[] e = zurueck(a, d);
        while (a.size() > 1) {
            double[] l = a.get(a.size() - 1), v = a.get(a.size() - 2);
            if (dist(l, e) < 1e-6) break;
            if (dist(v, l) + 1e-9 >= dist(v, e) + dist(e, l) - 1e-6 && dist(v, e) <= dist(v, l)) { a.set(a.size() - 1, e); break; }
            a.remove(a.size() - 1);
        }
    }

    /** Richtung (Einheit) des Zugs am Punkt d m vor seinem Ende (aus dem Stück 1 m davor). */
    static double[] richtungVor(List<double[]> a, double d) {
        double[] e = zurueck(a, d), v = zurueck(a, d + 1);
        double l = dist(v, e);
        return l > 1e-6 ? new double[] {(e[0] - v[0]) / l, (e[1] - v[1]) / l} : richtung(a, e);
    }

    /** Richtung (Einheit) des Zugs an seinem Ende e (vom vorletzten Punkt, der nicht e ist). */
    static double[] richtung(List<double[]> a, double[] e) {
        for (int i = a.size() - 1; i >= 0; i--) {
            double[] v = a.get(i);
            double l = dist(v, e);
            if (l > 0.5) return new double[] {(e[0] - v[0]) / l, (e[1] - v[1]) / l};
        }
        return new double[] {0, 1};
    }

    /**
     * Die Wendeschleife („Birne“) am Punkt (x, y) in Richtung (dx, dy): 60° rechts, 300° links, 60° rechts, je vom Halbmesser
     * r; zurück an (x, y) mit der Gegenrichtung. Punkte {x0, y0, …} alle höchstens 1 m, der erste und der letzte sind (x, y).
     */
    public static double[] birne(double x, double y, double dx, double dy, double r) {
        List<double[]> l = new ArrayList<>();
        double h = Math.atan2(dx, dy);                        // Kurs von Nord im Uhrzeigersinn
        double[] p = {x, y};
        l.add(p.clone());
        double[][] boegen = {{-60, r}, {300, r}, {-60, r}};  // negativ: rechts (Kurs nimmt zu)
        for (double[] bo : boegen) {
            double w = Math.toRadians(Math.abs(bo[0]));
            boolean rechts = bo[0] < 0;
            // Mittelpunkt: rechts von der Fahrtrichtung (Kurs + 90°) oder links (Kurs − 90°)
            double hm = h + (rechts ? Math.PI / 2 : -Math.PI / 2);
            double cx = p[0] + r * Math.sin(hm), cy = p[1] + r * Math.cos(hm);
            int n = Math.max(2, (int) Math.ceil(w * r / 1.0));
            double a0 = Math.atan2(p[0] - cx, p[1] - cy);    // Kurs vom Mittelpunkt zum Punkt
            for (int k = 1; k <= n; k++) {
                double a = a0 + (rechts ? 1 : -1) * w * k / n;
                l.add(new double[] {cx + r * Math.sin(a), cy + r * Math.cos(a)});
            }
            h += (rechts ? 1 : -1) * w;
            p = l.get(l.size() - 1);
        }
        l.set(l.size() - 1, new double[] {x, y});             // schließt (Rundung)
        double[] o = new double[2 * l.size()];
        for (int i = 0; i < l.size(); i++) { o[2 * i] = l.get(i)[0]; o[2 * i + 1] = l.get(i)[1]; }
        return o;
    }

    /** Knick am Punkt b zwischen a→b und b→c (Grad, 0 gerade, 180 kehrt um). */
    static double knick(double[] a, double[] b, double[] c) {
        double w1 = Math.atan2(b[1] - a[1], b[0] - a[0]), w2 = Math.atan2(c[1] - b[1], c[0] - b[0]);
        return Math.abs(Math.toDegrees(Math.IEEEremainder(w2 - w1, 2 * Math.PI)));
    }

    /** Douglas–Peucker mit {@link #GLATT}; feste Punkte bleiben. Gibt die Indizes der bleibenden Punkte zurück. */
    static int[] glaetten(List<double[]> p, Set<Integer> fest) {
        int n = p.size();
        boolean[] bleibt = new boolean[n];
        bleibt[0] = bleibt[n - 1] = true;
        for (int i : fest) bleibt[i] = true;
        // Kehren (p[i-1] = p[i+1]) und Knicke über 60° bleiben auch
        for (int i = 1; i < n - 1; i++) if (knick(p.get(i - 1), p.get(i), p.get(i + 1)) > 60) bleibt[i] = true;
        int a = 0;
        for (int i = 1; i < n; i++) if (bleibt[i]) { dp(p, a, i, bleibt); a = i; }
        int z = 0;
        for (boolean b : bleibt) if (b) z++;
        int[] r = new int[z];
        z = 0;
        for (int i = 0; i < n; i++) if (bleibt[i]) r[z++] = i;
        return r;
    }

    private static void dp(List<double[]> p, int a, int b, boolean[] bleibt) {
        if (b - a < 2) return;
        double best = -1;
        int k = -1;
        for (int i = a + 1; i < b; i++) {
            double d = strecke(p.get(a), p.get(b), p.get(i));
            if (d > best) { best = d; k = i; }
        }
        if (best > GLATT) {
            bleibt[k] = true;
            dp(p, a, k, bleibt);
            dp(p, k, b, bleibt);
        }
    }

    static double strecke(double[] a, double[] b, double[] p) {
        double dx = b[0] - a[0], dy = b[1] - a[1], l2 = dx * dx + dy * dy;
        double u = l2 > 0 ? Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / l2)) : 0;
        return Math.hypot(a[0] + u * dx - p[0], a[1] + u * dy - p[1]);
    }

    /** Abstand eines Punkts vom Ring {Ost[], Nord[]} (0 innen). */
    static double abstand(double[][] ring, double x, double y) {
        double[] xs = ring[0], ys = ring[1];
        int n = xs.length;
        boolean innen = false;
        double best = Double.MAX_VALUE;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) innen = !innen;
            best = Math.min(best, strecke(new double[] {xs[j], ys[j]}, new double[] {xs[i], ys[i]}, new double[] {x, y}));
        }
        return innen ? 0 : best;
    }

    static double dist(double[] a, double[] b) { return Math.hypot(a[0] - b[0], a[1] - b[1]); }

    /** Der Text der Datei (Format: Schlüssel = Wert, wie die Szenen). */
    static String text(List<Strecke> st, File osm, Set<String> arten, double[] anleger, double[] remise, List<Osm.Weg> wege) {
        StringBuilder b = new StringBuilder();
        b.append("# Kutschen (K3, Werkbuch HalligHooge 181): erzeugt von com.dan.steuerhaus.rundgang.KutschenBau (--kutschen) aus ")
                .append(osm.getName()).append(" (OSM, ODbL), ").append(Instant.now().truncatedTo(ChronoUnit.SECONDS)).append(".\n");
        b.append("# Nicht von Hand ändern: das Manifest (kutschen.*) ändern und --kutschen neu rechnen. Achsen der Wege in UTM 32;\n");
        b.append("# die App versetzt sie um 1,2 m nach rechts und rundet die Ecken aus. Halt = Name | Dauer (s) | Ost Nord.\n");
        b.append("kutschen.wege    = ").append(String.join(" ", new java.util.TreeSet<>(arten))).append('\n');
        b.append(String.format(Locale.ROOT, "kutschen.anleger = %.1f %.1f%n", anleger[0], anleger[1]));
        b.append(String.format(Locale.ROOT, "kutschen.remise  = %.1f %.1f%n", remise[0], remise[1]));
        for (Strecke s : st) {
            String k = "strecke." + s.name();
            b.append('\n');
            b.append(String.format(Locale.ROOT, "%s.laenge   = %.1f%n", k, s.laenge()));
            b.append(String.format(Locale.ROOT, "%s.wege     = %.3f%n", k, s.aufWegen()));
            b.append(String.format(Locale.ROOT, "%s.schleifen = %d%n", k, s.schleifen()));
            double[] be = s.belag(wege);                                    // seit K4
            StringBuilder bz = new StringBuilder();
            double[] je = new double[3];
            for (int i = 0; i < be.length; i += 2) {
                if (i > 0) bz.append("; ");
                bz.append(String.format(Locale.ROOT, "%.1f %d", be[i], (int) be[i + 1]));
                double bis = i + 2 < be.length ? be[i + 2] : s.laenge();
                je[(int) be[i + 1]] += bis - be[i];
            }
            b.append(String.format(Locale.ROOT, "# Belag: Asphalt %.0f m, Pflaster %.0f m, weich %.0f m (0 Asphalt, 1 Pflaster, 2 weich)%n", je[0], je[1], je[2]));
            b.append(k).append(".belag    = ").append(bz).append('\n');
            for (int i = 0; i < s.halte().size(); i++) {
                Halt h = s.halte().get(i);
                b.append(String.format(Locale.ROOT, "%s.halt.%d   = %s | %.0f | %.2f %.2f%n", k, i + 1, h.name(), h.dauer(), h.ost(), h.nord()));
            }
            b.append(k).append(".achse    = ");
            for (int i = 0; i < s.achse().length; i += 2) {
                if (i > 0) b.append(i % 16 == 0 ? " \\\n    " : "  ");
                b.append(String.format(Locale.ROOT, "%.2f %.2f", s.achse()[i], s.achse()[i + 1]));
            }
            b.append('\n');
        }
        return b.toString();
    }
}
