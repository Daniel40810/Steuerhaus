package com.dan.steuerhaus.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Kamera;
import com.dan.lauf.Kutschen;
import com.dan.lauf.Szenario;
import com.dan.steuerhaus.Manifest;
import com.dan.steuerhaus.ausgabe.Aufnahme;
import com.dan.steuerhaus.ausgabe.Postkarte;
import com.dan.steuerhaus.buehne.Orte;
import com.dan.steuerhaus.regie.Regiebuch;
import com.dan.steuerhaus.rundgang.Rundgang;
import com.dan.steuerhaus.rundgang.RundgangBau;

import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung K4 (Werkbuch HalligHooge 183): die Ausstellung der Pferdebusse, mit Karte, ohne Fenster.
 * <ol>
 * <li><b>Rundgang „Mit dem Pferdebus“</b> (F300 A, F301 A): die Quelle, das Regiebuch daraus (Befehle {@code kutsche},
 * {@code warte kutsche}), vier Abschnitte, der gerechnete Weg neben der Quelle.</li>
 * <li><b>Auf dem Bock</b> (Szenario „ruhig“, 30.10.2026): vom Kutschenplatz zur Hanswarft 4-fach Schritt für Schritt;
 * Hufschlag und Räder als Ton der Bühne; „Weiter“ über den Halt (Sprung der Uhr an die Abfahrt) ohne Sprung des Auges.</li>
 * <li><b>Postkarte vom Bock</b> (F303 A): Das Standbild nimmt die Gespanne, wie sie fahren; die Ausgabe stellt sie an die
 * Stellen aus der App ({@code --gespanne}); die Karte „Vom Bock“ in A6 mit 300 dpi.</li>
 * </ol>
 * <pre>  PferdebusCheck --manifest src\szenen\Hooge.steuerhaus [--bilder docs\status]</pre>
 */
public final class PferdebusCheck {
    static int steine, verstoesse;

    public static void main(String[] args) {
        File manifest = null, bilder = null;
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--manifest" -> manifest = new File(args[++i]);
                case "--bilder" -> bilder = new File(args[++i]);
                default -> throw new IllegalArgumentException("unbekannt: " + args[i]);
            }
        System.out.println("PferdebusCheck – K4 (Werkbuch HalligHooge 183)");
        long n0 = System.nanoTime();
        try {
            Manifest m = Manifest.lies(manifest);
            rundgang(m);
            aufDemBock(m, bilder != null ? bilder : new File("docs", "status"));
        } catch (Throwable x) {
            x.printStackTrace(System.out);
            pruefe(false, "Ablauf", x.toString(), "ohne Fehler");
        }
        System.out.printf(Locale.GERMAN, "%nDauer %.1f s%n", (System.nanoTime() - n0) / 1e9);
        System.out.println(steine + " Prüfsteine. " + (verstoesse == 0 ? "Alles in Ordnung." : verstoesse + (verstoesse == 1 ? " Verstoß." : " Verstöße.")));
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }

    static void info(String was, String text) { System.out.println("         " + was + ": " + text); }

    static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }

    // ------------------------------------------------------------------ 1

    static void rundgang(Manifest m) throws Exception {
        System.out.println("\n1 Rundgang „Mit dem Pferdebus“");
        File q = null;
        for (String d : m.nummern("rundgang.")) if (d.contains("pferdebus")) q = m.relativ(d);
        pruefe(q != null && q.isFile(), "Quelle im Manifest (rundgang.N)", q == null ? "fehlt" : q.getName(), "pferdebus.rundgang");
        if (q == null) return;
        Rundgang g = Rundgang.lies(q);
        pruefe(g.fehler.isEmpty() && g.werte.containsKey("kutsche"), "Quelle lesbar, auf dem Bock (kutsche = 1)", g.fehler.isEmpty() ? g.halte.size() + " Halte" : g.fehler.toString(), "ohne Fehler");
        String text = RundgangBau.regiebuchKutsche(g, List.of());          // der Ort unterwegs steht als Ost Nord in der Quelle
        Regiebuch rb = Regiebuch.lies(text, "pferdebus.weg");
        long klick = rb.zeilen.stream().filter(z -> z.befehl().equals("warte") && z.argumente().strip().equals("klick")).count();
        long ku = rb.zeilen.stream().filter(z -> z.befehl().equals("kutsche")).count();
        long wk = rb.zeilen.stream().filter(z -> z.befehl().equals("warte") && z.argumente().startsWith("kutsche")).count();
        pruefe(rb.fehler.isEmpty() && klick == 4 && ku == 4 && wk == 4, "Regiebuch: vier Abschnitte nach dem Plan der Kutschen (Kutschenplatz, Hanswarft, Kirchwarft, zurück)",
                f("%d Fehler, %d Abschnitte, %d Sprünge an eine Abfahrt, %d Warten auf den Bus (an, bei)", rb.fehler.size(), klick, ku, wk), "0, 4, 4, 4");
        File w = Rundgang.wegDatei(q);
        pruefe(w.isFile() && w.lastModified() >= q.lastModified(), "Der Weg liegt neben der Quelle (--wege)", w.getName() + (w.isFile() ? "" : " fehlt"), "da, neuer als die Quelle");
    }

    // ------------------------------------------------------------------ 2, 3

    static double[] auge(Kamera kb, double ts, Blick j) {
        Blick b = kb.weiter(1 / 30.0, ts, j);
        if (b == null) return null;
        j.richtung = b.richtung;                                            // wie die App: der letzte Blick geht ins nächste Bild
        j.neigung = b.neigung;
        return new double[] {b.ost, b.nord, b.hoehe, b.richtung};
    }

    /** Ein Standbild vom Bock (sonst am Kutschenplatz): holt das Wasser zur Zeit ts in die Bühne. */
    static void wasser(Aufnahme a, Kamera kb, double ts, Blick j) {
        Blick b = kb != null ? kb.weiter(1 / 30.0, ts, j) : null;
        if (b != null) j.richtung = b.richtung;
        if (b == null) {
            b = j.kopie();
            b.ost = 471345;
            b.nord = 6047943;
            b.hoehe = 5;
        }
        a.standbild(b, ts);
    }

    static void aufDemBock(Manifest m, File bilder) throws Exception {
        System.out.println("\n2 Auf dem Bock (Szenario ruhig, 30.10.2026)");
        List<Postkarte.Vorlage> vl = Postkarte.vorlagen(m, null);
        Postkarte.Vorlage v = Postkarte.vorlage(vl, "Vom Bock");
        pruefe(v.name().equals("Vom Bock"), "Vorlage der Postkarte „Vom Bock“ (F303 A)", v.toString() + ": " + v.titel() + " / " + v.zeile(), "da");
        Postkarte.Format fa = Postkarte.Format.A6;
        java.awt.Rectangle r = Postkarte.bildflaeche(fa.breite, fa.hoehe, v.stil());
        try (Aufnahme a = new Aufnahme(m, new Aufnahme.Optionen(r.width, r.height, 24, 1, 180, 0, false, 1958), s -> { })) {
            Szenario s = a.sz.szenario("ruhig");
            a.oeffne(s);
            Buehne b = a.b;
            Kutschen k = b.kutschen();
            pruefe(k != null, "Pferdebusse im Szenario", k == null ? "keine" : k.gespanne.length + " Gespanne", "3");
            if (k == null) return;
            double t0 = b.kutscheAb(1, "Kutschenplatz");
            pruefe(!Double.isNaN(t0), "Abfahrt von Gespann 1 am Kutschenplatz nach dem Plan", Double.isNaN(t0) ? "keine" : b.uhr().bei(t0).toString(), "30.10., nach dem Adler-Express");
            if (Double.isNaN(t0)) return;
            Ansicht bock = a.sz.ansicht("bock");
            // Abschnitt 2: 20 s vor der Abfahrt, dann 4-fach Schritt für Schritt bis zur Hanswarft
            double ts = t0 - 20, dt = 1 / 30.0;
            b.flotteBild(ts, 4, dt); b.kutschenBild(ts, 4, dt);
            Kamera kb = b.bordKamera(bock);
            Blick j = new Blick();
            j.groesse(r.width, r.height);
            // Fähren und Wasser wie in der App: die Flotte je Bild (Lauf K4: ohne sie lag die Fähre nie am Anleger, die Runde entfiel),
            // das Wasser aus einem Standbild je 10 min (die Bühne nimmt es aus dem letzten Bild)
            wasser(a, kb, ts, j);
            int proto = k.protokoll.size();
            double tWasser = ts;
            long seit = b.tonEreignisse.letzte();
            long[] huf = new long[3];
            int rollen = 0, fahrend = 0, bilderN = 0;
            boolean bei = false;
            while (!b.kutscheSteht(1, "Hanswarft") && ts < t0 + 3600) {
                ts += 4 * dt;
                b.flotteBild(ts, 4, dt); b.kutschenBild(ts, 4, dt);
                bilderN++;
                if (ts - tWasser >= 600) { wasser(a, kb, ts, j); tWasser = ts; }
                if (k.gespanne[0].v > 0.5) { fahrend++; if (b.rollen().length > 0) rollen++; }
                bei |= b.kutscheAbstand(1, 471040, 6047600) <= 60;
                for (Buehne.Ton t : b.toene(seit)) {
                    seit = t.nr();
                    if (t.art().equals("Huf Asphalt")) huf[0]++;
                    else if (t.art().equals("Huf Pflaster")) huf[1]++;
                    else if (t.art().equals("Huf weich")) huf[2]++;
                }
            }
            boolean an = b.kutscheSteht(1, "Hanswarft");
            synchronized (k.protokoll) { for (String z : k.protokoll.subList(proto, k.protokoll.size())) info("Kutschen", z); }
            pruefe(an && bei, "4-fach Schritt für Schritt vom Kutschenplatz zur Hanswarft (warte kutsche … bei, … an)",
                    f("an der Hanswarft %s nach %.1f min Szene (%d Bilder); an der Backenswarft vorbei: %s", an ? "angekommen" : "NICHT", (ts - t0 + 20) / 60, bilderN, bei ? "ja" : "nein"), "angekommen, ja");
            pruefe(huf[0] + huf[1] > 0 && fahrend > 0 && rollen == fahrend, "Ton der Bühne: Hufschlag nach Belag und rollende Räder (F302 A)",
                    f("Huf Asphalt %d, Pflaster %d, weich %d; Räder in %d von %d Bildern in Fahrt", huf[0], huf[1], huf[2], rollen, fahrend), "Hufe, Räder in allen");
            // Weiter über den Halt: die Uhr an die Abfahrt, das Auge bleibt
            double[] e1 = auge(kb, ts, j);
            double tH = b.kutscheAb(1, "Hanswarft");
            b.flotteBild(tH - 20, 1, dt); b.kutschenBild(tH - 20, 1, dt);
            double[] e2 = auge(kb, tH - 20, j);
            double sp = e1 == null || e2 == null ? Double.NaN : Math.sqrt(Math.pow(e1[0] - e2[0], 2) + Math.pow(e1[1] - e2[1], 2) + Math.pow(e1[2] - e2[2], 2));
            pruefe(sp <= 0.5, "„Weiter“ über den Halt an der Hanswarft ohne Sprung des Auges (kutsche 1 ab Hanswarft vor 20)",
                    f("Sprung der Uhr %.0f min, Weg des Auges %.2f m", (tH - 20 - ts) / 60, sp), "≤ 0,5 m");
            // 60 s 1-fach weiter, dann die Postkarte vom Bock
            System.out.println("\n3 Postkarte vom Bock");
            ts = tH - 20;
            for (int i = 0; i < 80 * 30; i++) { ts += dt; b.flotteBild(ts, 1, dt); b.kutschenBild(ts, 1, dt); }
            String vor = b.kutschenStellen();
            kb = b.bordKamera(bock);                                            // der Blick vom Bock frisch: nach vorn (Lauf K4b: seitlich)
            Blick bl = kb.weiter(dt, ts, j);
            if (bl == null) {
                pruefe(false, "Standbild vom Bock", "Gespann 1 nicht zu sehen", "auf dem Bock");
                return;
            }
            bl.groesse(r.width, r.height);
            double[] ea = {bl.ost, bl.nord, bl.hoehe};
            byte[] rgb = a.standbild(bl, ts);
            String nach = b.kutschenStellen();
            double[] eb = auge(kb, ts, j);
            double sp2 = Math.sqrt(Math.pow(ea[0] - eb[0], 2) + Math.pow(ea[1] - eb[1], 2) + Math.pow(ea[2] - eb[2], 2));
            pruefe(vor.equals(nach) && sp2 <= 0.3, "Standbild nimmt die Gespanne, wie sie fahren (Fehler aus K3)",
                    f("Stellen vorher „%s“, nachher „%s“; Auge %.2f m vom Bock", vor, nach, sp2), "gleich, ≤ 0,3 m");
            // die Ausgabe: an einer anderen Zeit nach dem Plan, dann an die Stellen aus der App
            b.kutschenStand(ts + 900);
            b.kutschenSetze(ts, vor);
            String aus = b.kutschenStellen();
            double[] ec = auge(kb, ts, j);
            double sp3 = Math.sqrt(Math.pow(ea[0] - ec[0], 2) + Math.pow(ea[1] - ec[1], 2) + Math.pow(ea[2] - ec[2], 2));
            pruefe(vor.equals(aus) && sp3 <= 0.3, "Ausgabe mit --gespanne: die Pferdebusse wie in der App",
                    f("Stellen „%s“, Auge %.2f m vom Bock", aus, sp3), "gleich, ≤ 0,3 m");
            b.bordKamera(null);
            // die Karte
            BufferedImage foto = new BufferedImage(r.width, r.height, BufferedImage.TYPE_INT_RGB);
            int[] px = new int[r.width * r.height];
            for (int i = 0; i < px.length; i++) px[i] = (rgb[3 * i] & 0xFF) << 16 | (rgb[3 * i + 1] & 0xFF) << 8 | rgb[3 * i + 2] & 0xFF;
            foto.setRGB(0, 0, r.width, r.height, px, 0, r.width);
            Buehne.Zustand z = new Buehne.Zustand();
            z.szenario = s;
            z.jetzt = b.uhr().bei(ts);
            z.blick = bl;
            z.wind = Double.NaN;
            z.pegel = Double.NaN;
            var w = Postkarte.werte(m, null, z, bock.name, Orte.lies(m, a.sz.gebiet(), null), java.time.ZoneId.of("Europe/Berlin"));
            String titel = Postkarte.fuelle(v.titel(), w), zeile = Postkarte.fuelle(v.zeile(), w);
            BufferedImage karte = Postkarte.gestalte(foto, fa.breite, fa.hoehe, v.stil(), titel, zeile, null);
            bilder.mkdirs();
            File ziel = new File(bilder, "K4_Postkarte_vom_Bock.png");
            Postkarte.schreibe(karte, fa.dpi, ziel);
            int dpi = Postkarte.dpi(ziel);
            BufferedImage gelesen = javax.imageio.ImageIO.read(ziel);
            pruefe(dpi == 300 && gelesen.getWidth() == 1748 && gelesen.getHeight() == 1240, "Postkarte „Vom Bock“ druckt: A6 mit 300 dpi",
                    f("%s: %d × %d, %d dpi; „%s“ / „%s“", ziel.getName(), gelesen.getWidth(), gelesen.getHeight(), dpi, titel, zeile), "1748 × 1240, 300 dpi");
        }
    }
}
