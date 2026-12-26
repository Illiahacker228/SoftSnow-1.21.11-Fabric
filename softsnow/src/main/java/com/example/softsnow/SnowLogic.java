package com.example.softsnow;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

public final class SnowLogic {
    private static final int COLUMNS_PER_TICK = 200;
    private static final Map<UUID, Vec3> LAST = new HashMap<>();
    private static final Map<UUID, Boolean> RIGHT = new HashMap<>();

    private static final Set<BlockPos> PLACED = new HashSet<>();
    private static ClientLevel world;
    private static int timer;

    public static void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level != world) {                 // сменили мир или сервер
            world = level;
            PLACED.clear();
            LAST.clear();
            RIGHT.clear();
        }
        if (level == null || client.player == null || client.isPaused()) return;
        if (level.dimension() != Level.OVERWORLD) return;
        Config c = Config.get();

        // убираем снег, под которым сломали блок
        if (++timer % 10 == 0) {
            PLACED.removeIf(pos -> {
                BlockState state = level.getBlockState(pos);
                if (!state.is(SoftSnow.SNOW)) return true;
                if (c.amount > 0 && state.canSurvive(level, pos)) return false;
                level.setBlock(pos, without(state), Block.UPDATE_CLIENTS);
                return true;
            });
        }

        if (c.footprints == Config.Footprints.PLAYERS) {
            for (AbstractClientPlayer p : level.players()) step(level, p, c);
        } else if (c.footprints == Config.Footprints.ALL) {
            for (Entity e : level.entitiesForRendering()) {
                if (e instanceof LivingEntity) step(level, e, c);
            }
        }

        RandomSource random = level.getRandom();
        weather(level, client.player.blockPosition(), c, random);
        for (int i = 0; i < COLUMNS_PER_TICK; i++) {
            int x = client.player.getBlockX() + random.nextInt(c.radius * 2 + 1) - c.radius;
            int z = client.player.getBlockZ() + random.nextInt(c.radius * 2 + 1) - c.radius;
            column(level, x, z, c, random);
        }
    }

    /** След ставится через каждый шаг, ноги чередуются. */
    private static void step(ClientLevel level, Entity e, Config c) {
        if (!e.onGround() || e.isSpectator()) return;
        Vec3 now = e.position();
        Vec3 last = LAST.get(e.getUUID());
        if (last != null && now.distanceToSqr(last) < 0.6) return;
        if (LAST.size() > 4096) LAST.clear();
        LAST.put(e.getUUID(), now);
        boolean right = !RIGHT.getOrDefault(e.getUUID(), false);
        RIGHT.put(e.getUUID(), right);
        BlockPos pos = e.blockPosition();
        BlockState state = level.getBlockState(pos);
        if (!state.is(SoftSnow.SNOW)) return;
        int print = 1 + Direction.fromYRot(e.getYRot()).get2DDataValue() + (right ? 4 : 0);
        level.setBlock(pos, state.setValue(SoftSnowBlock.PRINT, print).setValue(SoftSnowBlock.GRASS, false),
                Block.UPDATE_CLIENTS);
    }

    /** Что остаётся на месте нашего снега. */
    private static BlockState without(BlockState state) {
        return state.getValue(SoftSnowBlock.GRASS)
                ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    private static void weather(ClientLevel level, BlockPos center, Config c, RandomSource random) {
        if (c.weather == Config.Weather.OFF) return;
        boolean blizzard = c.weather == Config.Weather.BLIZZARD;
        int count = blizzard ? 90 : 14;
        int range = blizzard ? 12 : 18;
        for (int i = 0; i < count; i++) {
            double x = center.getX() + random.nextInt(range * 2 + 1) - range + random.nextDouble();
            double y = center.getY() + random.nextInt(blizzard ? 7 : 10) - (blizzard ? 1 : 0);
            double z = center.getZ() + random.nextInt(range * 2 + 1) - range + random.nextDouble();
            if (!level.canSeeSky(BlockPos.containing(x, y, z))) continue;
            double wind = blizzard ? 0.45 + random.nextDouble() * 0.2 : 0.01;
            level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, wind, blizzard ? -0.05 : -0.04, wind * 0.4);
        }
    }

    private static void column(ClientLevel level, int x, int z, Config c, RandomSource random) {
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) return;
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (level.getBlockState(pos.below()).is(SoftSnow.SNOW)) pos = pos.below();
        BlockState state = level.getBlockState(pos);

        if (state.is(SoftSnow.SNOW)) {
            if (c.amount == 0) {
                level.setBlock(pos, without(state), Block.UPDATE_CLIENTS);
                return;
            }
            int chance = c.healing == Config.Healing.FAST ? 15 : 120;
            if (c.healing == Config.Healing.OFF || random.nextInt(chance) != 0) return;
            int now = state.getValue(SoftSnowBlock.LEVEL);
            BlockState next = state.setValue(SoftSnowBlock.LEVEL, now + Integer.signum(target(x, z, c.amount) - now))
                    .setValue(SoftSnowBlock.PRINT, 0);          // след засыпало
            if (next != state) level.setBlock(pos, next, Block.UPDATE_CLIENTS);
            return;
        }

        boolean grass = c.underGrass && state.is(Blocks.SHORT_GRASS);
        if (c.amount == 0 || !(state.isAir() || grass)) return;
        if (!c.everywhere && !level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel())) return;
        if (level.getBrightness(LightLayer.BLOCK, pos) >= 10) return;
        BlockState snow = SoftSnow.SNOW.defaultBlockState()
                .setValue(SoftSnowBlock.LEVEL, target(x, z, c.amount))
                .setValue(SoftSnowBlock.GRASS, grass);
        if (snow.canSurvive(level, pos)) {
            level.setBlock(pos, snow, Block.UPDATE_CLIENTS);
            PLACED.add(pos);
        }
    }

    /** Плавные сугробы: соседние блоки отличаются всего на 1-2 пикселя. */
    static int target(int x, int z, int max) {
        double n = noise(x / 9.0, z / 9.0) * 0.75 + noise(x / 4.0 + 37, z / 4.0 + 91) * 0.25;
        n = Math.max(0, Math.min(1, (n - 0.2) / 0.6));
        return 1 + (int) Math.round(n * (max - 1));
    }

    private static double noise(double x, double z) {
        int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
        double tx = x - x0, tz = z - z0;
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        double a = hash(x0, z0) + (hash(x0 + 1, z0) - hash(x0, z0)) * tx;
        double b = hash(x0, z0 + 1) + (hash(x0 + 1, z0 + 1) - hash(x0, z0 + 1)) * tx;
        return a + (b - a) * tz;
    }

    private static double hash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0;
    }
}
