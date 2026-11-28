package com.stonytark.magnetization.gametest;

import com.stonytark.magnetization.Magnetization;
import com.stonytark.magnetization.registry.MagBlocks;
import com.stonytark.magnetization.registry.MagFeatures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.configurations.GeodeConfiguration;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Real configured features against controlled terrain, without touching other test structures. */
@GameTestHolder("magnetization_regressions")
@PrefixGameTestTemplate(false)
public final class EndGeodeGameTests {
    private static final BlockPos ORIGIN = new BlockPos(15, 64, 15);

    @SuppressWarnings("unchecked")
    private static ConfiguredFeature<GeodeConfiguration, ?> feature(GameTestHelper helper, String id) {
        return (ConfiguredFeature<GeodeConfiguration, ?>) helper.getLevel().registryAccess()
                .registryOrThrow(Registries.CONFIGURED_FEATURE).get(Magnetization.id(id));
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void separatePalettesAndBuriedGeneration(GameTestHelper helper) {
        final var end = feature(helper, "helium_3_geode_end");
        final var overworld = feature(helper, "helium_3_geode");
        helper.assertTrue(end.feature() == MagFeatures.END_HELIUM_3_GEODE.get(), "Wrong End generator");
        for (String id : new String[]{"helium_3_geode", "helium_3_geode_end"}) {
            final var placed = helper.getLevel().registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                    .get(Magnetization.id(id));
            helper.assertTrue(placed.feature().value() == feature(helper, id), "Wrong configured reference: " + id);
        }
        helper.assertTrue(overworld.config().geodeLayerSettings.middleLayer == 3.2,
                "Overworld layer thickness changed");
        helper.assertTrue(end.config().geodeLayerSettings.middleLayer == 2.7, "End calcite not thinned");
        for (int seed = 0; seed < 8; seed++) {
            final Terrain terrain = new Terrain(helper, pos -> true);
            helper.assertTrue(end.place(terrain.level, helper.getLevel().getChunkSource().getGenerator(),
                    RandomSource.create(seed), ORIGIN), "Buried geode rejected: " + seed);
            helper.assertTrue(terrain.writes.containsValue(MagBlocks.HELIUM_3_GEODE.get().defaultBlockState()),
                    "Missing helium-3 lining");
            helper.assertTrue(terrain.writes.containsValue(Blocks.CALCITE.defaultBlockState()), "Missing calcite");
            helper.assertTrue(terrain.writes.containsValue(Blocks.END_STONE.defaultBlockState()), "Missing End shell");
            helper.assertTrue(!terrain.writes.containsValue(Blocks.SMOOTH_BASALT.defaultBlockState()), "Basalt in End");
            helper.assertTrue(terrain.writes.keySet().stream().allMatch(pos ->
                    Math.abs(pos.getX() - ORIGIN.getX()) <= 16 && Math.abs(pos.getY() - ORIGIN.getY()) <= 16
                            && Math.abs(pos.getZ() - ORIGIN.getZ()) <= 16), "Writes escaped containment border");
            helper.assertTrue(terrain.writes.keySet().stream().map(pos -> pos.getX() >> 4).distinct().count() > 1,
                    "Fixture did not exercise chunk crossing");
        }
        final Terrain overworldTerrain = new Terrain(helper, pos -> true);
        helper.assertTrue(overworld.place(overworldTerrain.level, helper.getLevel().getChunkSource().getGenerator(),
                RandomSource.create(0), ORIGIN), "Overworld generation failed");
        helper.assertTrue(overworldTerrain.writes.containsValue(Blocks.SMOOTH_BASALT.defaultBlockState()),
                "Overworld lost basalt shell");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void overworldCracksPreserveMoreLining(GameTestHelper helper) {
        final var current = feature(helper, "helium_3_geode");
        final var c = current.config();
        final var oldConfig = new GeodeConfiguration(c.geodeBlockSettings, c.geodeLayerSettings,
                new net.minecraft.world.level.levelgen.GeodeCrackSettings(0.95, 2.0, 2),
                c.usePotentialPlacementsChance, c.useAlternateLayer0Chance, c.placementsRequireLayer0Alternate,
                c.outerWallDistance, c.distributionPoints, c.pointOffset, c.minGenOffset, c.maxGenOffset,
                c.noiseMultiplier, c.invalidBlocksThreshold);
        final var previous = new ConfiguredFeature<>(net.minecraft.world.level.levelgen.feature.Feature.GEODE, oldConfig);
        long oldLining = 0;
        long newLining = 0;
        for (int seed = 0; seed < 32; seed++) {
            final Terrain before = new Terrain(helper, pos -> true);
            final Terrain after = new Terrain(helper, pos -> true);
            helper.assertTrue(previous.place(before.level, helper.getLevel().getChunkSource().getGenerator(),
                    RandomSource.create(seed), ORIGIN), "Baseline geode failed");
            helper.assertTrue(current.place(after.level, helper.getLevel().getChunkSource().getGenerator(),
                    RandomSource.create(seed), ORIGIN), "Updated geode failed");
            oldLining += before.writes.values().stream().filter(s -> s.is(MagBlocks.HELIUM_3_GEODE.get())).count();
            newLining += after.writes.values().stream().filter(s -> s.is(MagBlocks.HELIUM_3_GEODE.get())).count();
            helper.assertTrue(after.writes.containsValue(Blocks.SMOOTH_BASALT.defaultBlockState()), "Lost basalt shell");
            helper.assertTrue(after.writes.containsValue(Blocks.CALCITE.defaultBlockState()), "Lost calcite layer");
        }
        helper.assertTrue(newLining > oldLining, "Smaller cracks did not preserve more lining across 32 seeds");
        helper.assertTrue(feature(helper, "helium_3_geode_end").config().geodeCrackSettings.generateCrackChance == 0.95,
                "Overworld tuning changed End crack behavior");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void exposedAndUnavailableTerrainIsRejectedWithoutSideEffects(GameTestHelper helper) {
        final var end = feature(helper, "helium_3_geode_end");
        final java.util.List<Predicate<BlockPos>> cases = java.util.List.of(
                pos -> false, // void
                pos -> Math.abs(pos.getY() - 64) < 8, // thin island
                pos -> pos.getY() < 81, // top border exposed
                pos -> pos.getY() > 47, // bottom border exposed
                pos -> pos.getX() < 32, // side border exposed
                pos -> !pos.equals(ORIGIN.offset(17, 17, 17))); // last border corner
        for (var solid : cases) {
            assertRejected(helper, end, new Terrain(helper, solid), ORIGIN);
        }
        final Terrain missing = new Terrain(helper, pos -> true);
        missing.missingChunk = true;
        assertRejected(helper, end, missing, ORIGIN);
        helper.assertTrue(missing.reads == 0, "Read blocks before checking chunk availability");
        for (int y : new int[]{0, 255}) {
            final Terrain bounds = new Terrain(helper, pos -> true);
            assertRejected(helper, end, bounds, new BlockPos(15, y, 15));
            helper.assertTrue(bounds.reads == 0, "Read blocks outside build height");
        }
        helper.succeed();
    }

    private static void assertRejected(GameTestHelper helper, ConfiguredFeature<GeodeConfiguration, ?> feature,
                                       Terrain terrain, BlockPos origin) {
        final var random = RandomSource.create(1234);
        helper.assertTrue(!feature.place(terrain.level, helper.getLevel().getChunkSource().getGenerator(),
                random, origin), "Unsuitable terrain accepted");
        helper.assertTrue(terrain.writes.isEmpty(), "Rejected attempt mutated terrain");
        helper.assertTrue(random.nextLong() == RandomSource.create(1234).nextLong(), "Rejection consumed randomness");
    }

    /** Infinite End stone with explicit holes, height bounds, and a missing-chunk switch. */
    private static final class Terrain {
        final Map<BlockPos, BlockState> writes = new HashMap<>();
        final WorldGenLevel level;
        boolean missingChunk;
        int reads;

        Terrain(GameTestHelper helper, Predicate<BlockPos> solid) {
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> {
                        return switch (method.getName()) {
                            case "ensureCanWrite" -> true;
                            case "isOutsideBuildHeight" -> {
                                int y = args[0] instanceof BlockPos pos ? pos.getY() : (Integer) args[0];
                                yield y < 0 || y >= 256;
                            }
                            case "hasChunk" -> !missingChunk || (Integer) args[0] != 2;
                            case "getBlockState" -> {
                                reads++;
                                final BlockPos pos = (BlockPos) args[0];
                                yield writes.getOrDefault(pos, solid.test(pos)
                                        ? Blocks.END_STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                            }
                            case "setBlock" -> {
                                writes.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                                yield true;
                            }
                            case "getFluidState" -> Blocks.AIR.defaultBlockState().getFluidState();
                            case "getSeed" -> 0L;
                            default -> method.invoke(helper.getLevel(), args);
                        };
                    });
        }
    }
}
