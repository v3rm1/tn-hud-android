package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** OsmGrid: which squares an area needs, what moving on adds, and lines shared between squares */
public class OsmGridTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("a point's square", OsmGrid.cell(52.37) + " " + OsmGrid.cell(-0.01), "1309 -1");
        is("on an edge: the square it starts", OsmGrid.cell(52.36) + " " + OsmGrid.cell(9.72), "1309 243");
        List<int[]> one = OsmGrid.cells(52.29, 52.45, 9.665, 9.775), next = OsmGrid.cells(52.29, 52.45, 9.705, 9.815);
        is("a home map's squares", one.size(), 20);
        ArrayList<int[]> fresh = new ArrayList<int[]>();
        for (int[] q : next) { boolean had = false; for (int[] p : one) if (p[0] == q[0] && p[1] == q[1]) had = true; if (!had) fresh.add(q); }
        is("3 km on: one column more", fresh.size(), 5);
        is("a country: none", OsmGrid.cells(47, 55, 6, 15).size(), 0);

        is("rows joined", OsmGrid.boxes(OsmGrid.cells(52.37, 52.41, 9.73, 9.77)), "[(52.36,9.72,52.40,9.80), (52.40,9.72,52.44,9.80)]");
        List<int[]> gap = OsmGrid.cells(52.37, 52.37, 9.73, 9.81); gap.remove(1);
        is("a gap splits a row", OsmGrid.boxes(gap), "[(52.36,9.72,52.40,9.76), (52.36,9.80,52.40,9.84)]");
        is("a query over boxes", OsmGrid.each("way[x]", OsmGrid.boxes(gap)), "way[x](52.36,9.72,52.40,9.76);way[x](52.36,9.80,52.40,9.84);");

        LinkedHashMap<String, StringBuilder> into = new LinkedHashMap<String, StringBuilder>();
        for (int[] c : OsmGrid.cells(52.37, 52.37, 9.73, 9.85)) into.put(OsmGrid.key(c[0], c[1]), new StringBuilder());
        OsmGrid.share("0;52.37000,9.73000,52.37000,9.81000\n1;52.37000,9.85000,52.90000,9.85000\nS;52.37000,9.77000;Central;x\nbad\n", into);
        is("a long stretch is in the square it passes", into.get("1309_244"), "0;52.37000,9.73000,52.37000,9.81000\nS;52.37000,9.77000;Central;x\n");
        is("ends there", into.get("1309_245"), "0;52.37000,9.73000,52.37000,9.81000\n");
        is("other squares are left alone", into.get("1309_246") + "" + into.size(), "1;52.37000,9.85000,52.90000,9.85000\n4");
        float[][] p = OsmGrid.points("S;52.37000,9.77000;Central;x");
        is("a stop's point", p[0].length + " " + p[0][0] + " " + p[1][0], "1 52.37 9.77");
        System.out.println(fail == 0 ? "OsmGridTest ok" : "OsmGridTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
