package com.whitemode;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.IntValue WHITE_SECONDS = B.defineInRange("whiteModeSeconds", 600, 10, 36000);
    public static final ModConfigSpec.BooleanValue DESTROY_BLOCKS = B.define("destroyBlocks", true);
    public static final ModConfigSpec.BooleanValue LOAD_CHUNKS = B.comment("Generate/load far chunks so attacks reach their full range")
            .define("loadChunksForAttacks", true);
    public static final ModConfigSpec.IntValue THRUST_RADIUS = B.defineInRange("thrustRadius", 15, 3, 64);
    public static final ModConfigSpec.IntValue CHARGED_RADIUS = B.defineInRange("chargedThrustRadius", 30, 3, 96);
    public static final ModConfigSpec.IntValue SLASH_RADIUS = B.comment("Half width of the sweeping slash")
            .defineInRange("slashRadius", 5, 1, 32);
    public static final ModConfigSpec.IntValue CRATER_DEPTH = B.comment("Depth of the R skill crater, 0 = no crater")
            .defineInRange("craterDepth", 30, 0, 120);
    public static final ModConfigSpec.IntValue BLOCKS_PER_TICK = B.defineInRange("maxBlocksPerTick", 50000, 1000, 1000000);
    public static final ModConfigSpec SPEC = B.build();
}
