package com.p1nero.tudigong;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ClientPreferences {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue JOURNEY = BUILDER.define("journeymap_waypoints", true);
    public static final ModConfigSpec.BooleanValue XAERO = BUILDER.define("xaero_waypoints", true);
    public static final ModConfigSpec.BooleanValue TYPEWRITER = BUILDER.define("typewriter", true);
    public static final ModConfigSpec.BooleanValue ROTATE = BUILDER.define("rotate_previews", true);
    public static final ModConfigSpec.BooleanValue MIST = BUILDER.define("spirit_mist", true);
    public static final ModConfigSpec.BooleanValue CHIME = BUILDER.define("talisman_chime", true);
    public static final ModConfigSpec.BooleanValue DARK_THEME = BUILDER.define("dark_theme", true);
    public static final ModConfigSpec SPEC = BUILDER.build();

    private ClientPreferences() {}
}
