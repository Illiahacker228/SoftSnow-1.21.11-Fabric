package com.example.softsnow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class SnowLogic {
    // за тик проверяется столько столбцов: снег вокруг появляется почти мгновенно
    private static final int COLUMNS_PER_TICK = 3000;

    private static final Map<UUID, Vec3> LAST = new HashMap<>();
    private static final Set<UUID> RIGHT = new HashSet<>();
    private static final Set<BlockPos> PLACED = new HashSet<>();
    private static final List<int[]> OFFSETS = new ArrayList<>();
    private static ClientLevel world;
    private static int offsetsRadius, cursor, timer;

    public static void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level != world) {
            world = level;
            PLACED.clear();
            LAST.clear();
            cursor = 0;
        }
        if (level == null || client.player == null || client.isPaused()) return;
        if (level.dimension() == Level.NETHER || level.dimension() == Level.END) return;
        Config c = Config.get();

        if (++timer % 10 == 0) {
            PLACED.removeIf(pos -> {
                BlockState state = level.getBlockState(pos);
                if (!state.is(SoftSnow.SNOW)) return true;
                if (state.canSurvive(level, pos)) return false;
                level.setBlock(pos, without(state), Block.UPDATE_CLIENTS);
                return true;
            });
        }

        if (offsetsRadius != c.radius) buildOffsets(c.radius);
        int px = client.player.getBlockX(), pz = client.player.getBlockZ();
        // ближайшее к игроку обновляется каждый тик, остальное по кругу
        for (int i = 0; i < 300 && i < OFFSETS.size(); i++) {
            column(level, px + OFFSETS.get(i)[0], pz + OFFSETS.get(i)[1], c);
        }
        for (int i = 0; i < COLUMNS_PER_TICK && i < OFFSETS.size(); i++) {
            int[] o = OFFSETS.get(cursor++ % OFFSETS.size());
            column(level, px + o[0], pz + o[1], c);
        }
        cursor %= OFFSETS.size();

        switch (c.prints) {
            case ME -> step(client, level, client.player, c);
            case PLAYERS -> {
                for (Player p : level.players()) step(client, level, p, c);
            }
            case ALL -> {
                for (Entity e : level.entitiesForRendering()) {
                    if (e instanceof LivingEntity) step(client, level, e, c);
                }
            }
            default -> { }
        }
        weather(client, level, c);
    }

    private static void buildOffsets(int radius) {
        offsetsRadius = radius;
        cursor = 0;
        OFFSETS.clear();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) OFFSETS.add(new int[]{x, z});
        }
        OFFSETS.sort(Comparator.comparingInt((int[] o) -> o[0] * o[0] + o[1] * o[1]));
    }

    private static BlockState without(BlockState state) {
        return state.getValue(SoftSnowBlock.GRASS)
                ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    private static void column(ClientLevel level, int x, int z, Config c) {
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) return;
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        if (level.getBlockState(pos.below()).is(SoftSnow.SNOW)) pos = pos.below();
        BlockState state = level.getBlockState(pos);
        int height = c.drifts ? drift(x, z, c.height) : c.height;

        if (state.is(SoftSnow.SNOW)) {
            if (state.getValue(SoftSnowBlock.LEVEL) != height) {
                level.setBlock(pos, state.setValue(SoftSnowBlock.LEVEL, height), Block.UPDATE_CLIENTS);
            }
            return;
        }
        boolean grass = c.underGrass && state.is(Blocks.SHORT_GRASS);
        if (!(state.isAir() || grass)) return;
        if (c.coldOnly && !level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel())) return;
        BlockState snow = SoftSnow.SNOW.defaultBlockState()
                .setValue(SoftSnowBlock.LEVEL, height).setValue(SoftSnowBlock.GRASS, grass);
        if (snow.canSurvive(level, pos)) {
            level.setBlock(pos, snow, Block.UPDATE_CLIENTS);
            PLACED.add(pos);
        }
    }

    /** Отпечаток точно под ногой, по направлению движения. */
    private static void step(Minecraft client, ClientLevel level, Entity e, Config c) {
        if (!e.onGround() || e.isSpectator()) return;
        Vec3 now = e.position();
        if (LAST.size() > 4096) LAST.clear();
        Vec3 last = LAST.putIfAbsent(e.getUUID(), now);
        if (last == null) return;
        double dx = now.x - last.x, dz = now.z - last.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 0.55) return;
        LAST.put(e.getUUID(), now);
        if (length > 3) return;                      // телепорт
        boolean right = RIGHT.add(e.getUUID());
        if (!right) RIGHT.remove(e.getUUID());

        BlockPos pos = e.blockPosition();
        double side = right ? 0.14 : -0.14;
        double x = now.x - dz / length * side;
        double z = now.z + dx / length * side;
        BlockState state = level.getBlockState(BlockPos.containing(x, pos.getY(), z));
        if (!state.is(SoftSnow.SNOW)) return;
        double y = pos.getY() + state.getValue(SoftSnowBlock.LEVEL) / 16.0 + 0.004;
        double yaw = Math.atan2(-dx, dz);
        client.particleEngine.createParticle(SoftSnow.FOOTPRINT, x, y, z, right ? 1 : 0, yaw, 0);
    }

    private static void weather(Minecraft client, ClientLevel level, Config c) {
        if (c.sky == Config.Weather.OFF) return;
        boolean blizzard = c.sky == Config.Weather.BLIZZARD;
        RandomSource random = level.getRandom();
        BlockPos center = client.player.blockPosition();
        for (int i = 0; i < (blizzard ? 90 : 14); i++) {
            int range = blizzard ? 12 : 18;
            double x = center.getX() + random.nextInt(range * 2 + 1) - range + random.nextDouble();
            double y = center.getY() + random.nextInt(8);
            double z = center.getZ() + random.nextInt(range * 2 + 1) - range + random.nextDouble();
            if (!level.canSeeSky(BlockPos.containing(x, y, z))) continue;
            double wind = blizzard ? 0.5 : 0.01;
            level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, wind, -0.04, wind * 0.4);
        }
    }

    private static int drift(int x, int z, int max) {
        double n = (Math.sin(x * 0.23) + Math.cos(z * 0.19) + Math.sin((x + z) * 0.11)) / 6 + 0.5;
        return 1 + (int) Math.round(Math.max(0, Math.min(1, n)) * (max - 1));
    }
}
