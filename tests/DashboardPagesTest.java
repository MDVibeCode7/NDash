package one.ndash;

import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import one.ndash.DashboardPages.Dashboard;
import static one.ndash.DashboardPages.Dashboard.*;
import static one.ndash.NDashSettingsTest.require;

public final class DashboardPagesTest {
    public static void main(String[] args) throws Exception {
        DashboardPages normal = DashboardPages.defaults(false);
        require(normal.count() == 3 && normal.start == STREET && normal.index(MY_DASH) == -1, "old defaults");
        require(DashboardPages.restore(null, true).at(3) == MY_DASH, "old tab on");
        for (String bad : new String[]{"", "STREET", "STREET,STREET,DRAG,MY_DASH:STREET",
                "STREET,TRACK,DRAG,-MY_DASH:MY_DASH", "-STREET,-TRACK,-DRAG,-MY_DASH:TRACK",
                "STREET,TRACK,DRAG,OTHER:TRACK", "STREET,TRACK,DRAG,MY_DASH:TRACK:", "STREET,TRACK,,MY_DASH:TRACK"})
            require(DashboardPages.restore(bad, false).encode().equals(normal.encode()), "corrupt " + bad);
        DashboardPages solo = normal.onlyMyDash();
        require(solo.count() == 1 && solo.at(0) == MY_DASH && solo.start == MY_DASH && solo.toggle(MY_DASH) == solo, "last visible");
        require(normal.primary(MY_DASH).count() == 4 && normal.primary(MY_DASH).start == MY_DASH, "direct start reveals page");
        require(normal.move(STREET,-1)==normal && normal.move(MY_DASH,1)==normal, "bounded");
        require(normal.move(TRACK,-1).toggle(STREET).start == TRACK, "hidden primary falls to first shown");
        Set<String> checked = new HashSet<>();
        java.util.ArrayDeque<DashboardPages> queue = new java.util.ArrayDeque<>();
        queue.add(normal);
        while (!queue.isEmpty()) {
            DashboardPages p = queue.remove();
            String key = p.encode();
            if (!checked.add(key)) continue;
            DashboardPages q = DashboardPages.restore(key, false);
            require(q.encode().equals(key) && q.count() > 0 && q.index(q.start) >= 0, "valid restart");
            int index = 0;
            for (int i=0; i<4; i++) {
                Dashboard d = q.row(i);
                if (q.index(d) >= 0) {
                    require(q.index(d) == index && q.at(index++) == d, "matching swipe order");
                }
                DashboardPages hidden = q.toggle(d);
                require(hidden.index(hidden.start)>=0 && (hidden.start==q.start || hidden.start==hidden.at(0)), "fallback");
                require(q.primary(d).start == d, "primary");
                queue.add(hidden); queue.add(q.primary(d));
                for (int step : new int[]{-1,1}) {
                    DashboardPages moved = q.move(d,step);
                    if (moved != q) require(moved.row(i+step)==d && moved.start==q.start && moved.count()==q.count(), "move");
                    queue.add(moved);
                }
            }
            require(index == q.count() && q.encode().equals(key), "immutable");
        }
        require(checked.size() == 24 * 4 * 8, "all orders, starts and visibility choices");
        Map<String,Object> values = new HashMap<>();
        values.put(DashboardPages.KEY, solo.encode());
        require(values.equals(RadioSnapshot.read(RadioSnapshot.write(values))), "radio backup round trip");
        System.out.println("PASS: " + checked.size() + " page configurations, Back target, invalid settings, migration and radio backup.");
    }
}
