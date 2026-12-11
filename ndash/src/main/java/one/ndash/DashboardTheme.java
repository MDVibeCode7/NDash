package one.ndash;

/** Original NDash palettes; the tach treatment and contrast change with each theme. */
enum DashboardTheme {
    CARBON("N Carbon", "Carbon weave · red segmented sweep", true, true,
            0xff0c0c0f, 0xff151416, 0xff373135, 0xfffff7f7, 0xffbfafb2, 0xffff364b, 0xff4b252c),
    ORIGINAL("N Original", "Blue-grey · continuous ice-blue sweep", false, false,
            0xff141f2a, 0xff1c2b39, 0xff3a5165, 0xfff2f9ff, 0xffb3c9dc, 0xff8fe1ff, 0xff3d556a),
    ARCTIC("Arctic White", "Light panels · continuous steel-blue sweep", false, false,
            0xffe7edf2, 0xfffdfefe, 0xffb7c5d1, 0xff172638, 0xff4f6578, 0xff1f648f, 0xffcbd8e2),
    PURE("Pure Black", "Black field · white sweep", false, false,
            0xff000000, 0xff0d0d0d, 0xff333333, 0xfff5f5f5, 0xffb3b3b3, 0xfff5f5f5, 0xff353535),
    ICE("N Black Ice", "Black field · segmented Performance Blue", false, true,
            0xff020406, 0xff0b1117, 0xff2b3947, 0xfff2f8ff, 0xffabc0d6, 0xffa4d4ff, 0xff273a4d);

    final String title, description;
    final boolean carbon, segmented;
    final int background, panel, border, text, dim, accent, track;

    DashboardTheme(String title, String description, boolean carbon, boolean segmented,
                   int background, int panel, int border, int text, int dim, int accent, int track) {
        this.title = title;
        this.description = description;
        this.carbon = carbon;
        this.segmented = segmented;
        this.background = background;
        this.panel = panel;
        this.border = border;
        this.text = text;
        this.dim = dim;
        this.accent = accent;
        this.track = track;
    }

    int recording() { return this == ARCTIC ? 0xffa81f35 : 0xffff7080; }

    DashboardTheme headerPalette() { return this == ARCTIC ? ORIGINAL : this; }

    static DashboardTheme restore(String id) {
        for (DashboardTheme value : values()) if (value.name().equals(id)) return value;
        return CARBON;
    }
}
