package com.example.softsnow;

import java.util.ArrayDeque;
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
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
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
    private static final ArrayDeque<Track> TRACKS = new ArrayDeque<>();
    private record Track(BlockPos pos, int quarter, long time) {}
    private static ClientLevel world;
    private static int offsetsRadius, cursor, timer;

    public static void tick(Minecraft client) {
        ClientLevel level = client.level;
        if (level != world) {
            world = level;
            PLACED.clear();
            LAST.clear();
            TRACKS.clear();
            cursor = 0;
        }
        if (level == null || client.player == null || client.isPaused()) return;
        if (level.dimension() == Level.NETHER || level.dimension() == Level.END) return;
        Config c = Config.get();

        // выключили мод: убираем всё
        if (!c.enabled) {
            for (BlockPos pos : PLACED) {
                BlockState state = level.getBlockState(pos);
                if (isOurs(state)) level.setBlock(pos, without(state), Block.UPDATE_CLIENTS);
            }
            PLACED.clear();
            TRACKS.clear();
            return;
        }

        if (++timer % 10 == 0) {
            PLACED.removeIf(pos -> {
                BlockState state = level.getBlockState(pos);
                if (!isOurs(state)) return true;
                if (snowFor(level, pos, state.getValue(SoftSnowBlock.LEVEL), c) != null) return false;
                level.setBlock(pos, without(state), Block.UPDATE_CLIENTS);
                return true;
            });
            fadeTracks(level, c);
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

        switch (c.tracks) {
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

    private static boolean isOurs(BlockState state) {
        return state.is(SoftSnow.SNOW) || state.is(SoftSnow.SHAPED);
    }

    private static BlockState without(BlockState state) {
        return state.is(SoftSnow.SHAPED) && state.getValue(ShapedSnowBlock.SHAPE) == ShapedSnowBlock.Shape.GRASS
                ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.AIR.defaultBlockState();
    }

    /** Невидимые блоки сервера: снег кладём под них, а не на них. */
    private static boolean invisible(BlockState state) {
        return state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT) || state.is(Blocks.STRUCTURE_VOID);
    }

    /** Какой снег должен лежать в этой клетке, или null. */
    private static BlockState snowFor(ClientLevel level, BlockPos pos, int height, Config c) {
        BlockState here = level.getBlockState(pos);
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (invisible(below)) return null;
        ShapedSnowBlock.Shape shape = null;
        if (below.getBlock() instanceof SlabBlock && below.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) {
            shape = ShapedSnowBlock.Shape.SLAB;
        } else if (below.getBlock() instanceof StairBlock && below.getValue(StairBlock.HALF) == Half.BOTTOM) {
            shape = switch (below.getValue(StairBlock.FACING)) {
                case EAST -> ShapedSnowBlock.Shape.EAST;
                case SOUTH -> ShapedSnowBlock.Shape.SOUTH;
                case WEST -> ShapedSnowBlock.Shape.WEST;
                default -> ShapedSnowBlock.Shape.NORTH;
            };
        } else if (!Block.isFaceFull(below.getCollisionShape(level, belowPos), Direction.UP)) {
            return null;
        } else {
            boolean grass = here.is(Blocks.SHORT_GRASS)
                    || (here.is(SoftSnow.SHAPED) && here.getValue(ShapedSnowBlock.SHAPE) == ShapedSnowBlock.Shape.GRASS);
            if (grass) {
                if (!c.underGrass) return null;
                shape = ShapedSnowBlock.Shape.GRASS;
            }
        }
        if (shape != null) {
            return SoftSnow.SHAPED.defaultBlockState()
                    .setValue(SoftSnowBlock.LEVEL, height).setValue(ShapedSnowBlock.SHAPE, shape);
        }
        BlockState snow = SoftSnow.SNOW.defaultBlockState().setValue(SoftSnowBlock.LEVEL, height);
        if (here.is(SoftSnow.SNOW)) {                       // следы сохраняем
            for (IntegerProperty p : SoftSnowBlock.PRINTS) snow = snow.setValue(p, here.getValue(p));
        }
        return snow;
    }

    private static void column(ClientLevel level, int x, int z, Config c) {
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) return;
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
        // спускаемся сквозь невидимые барьеры до настоящей поверхности
        for (int i = 0; i < 12; i++) {
            BlockState under = level.getBlockState(pos.below());
            if (isOurs(under)) { pos = pos.below(); break; }
            if (!(invisible(under) || (i > 0 && under.isAir()))) break;
            pos = pos.below();
        }
        BlockState state = level.getBlockState(pos);
        if (!(state.isAir() || state.is(Blocks.SHORT_GRASS) || isOurs(state))) return;
        if (c.coldOnly && !level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel())) return;
        BlockState snow = snowFor(level, pos, c.drifts ? drift(x, z, c.height) : c.height, c);
        if (snow != null && snow != state) {
            level.setBlock(pos, snow, Block.UPDATE_CLIENTS);
            PLACED.add(pos);
        }
    }

    private static void fadeTracks(ClientLevel level, Config c) {
        long now = System.currentTimeMillis();
        while (!TRACKS.isEmpty() && now - TRACKS.peekFirst().time() > c.printSeconds * 1000L) {
            Track t = TRACKS.pollFirst();
            BlockState state = level.getBlockState(t.pos());
            if (state.is(SoftSnow.SNOW)) {
                level.setBlock(t.pos(), state.setValue(SoftSnowBlock.PRINTS[t.quarter()], 0), Block.UPDATE_CLIENTS);
            }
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

        double side = right ? 0.2 : -0.2;
        double x = now.x - dz / length * side;
        double z = now.z + dx / length * side;
        BlockPos pos = BlockPos.containing(x, now.y + 0.01, z);
        BlockState state = level.getBlockState(pos);
        if (!state.is(SoftSnow.SNOW)) return;
        int quarter = (x - pos.getX() >= 0.5 ? 1 : 0) + (z - pos.getZ() >= 0.5 ? 2 : 0);
        int axis = Math.abs(dz) >= Math.abs(dx) ? 1 : 2;
        level.setBlock(pos, state.setValue(SoftSnowBlock.PRINTS[quarter], axis), Block.UPDATE_CLIENTS);
        TRACKS.addLast(new Track(pos, quarter, System.currentTimeMillis()));
    }

    private static void weather(Minecraft client, ClientLevel level, Config c) {
        if (c.wind == Config.Weather.OFF) return;
        boolean blizzard = c.wind == Config.Weather.BLIZZARD;
        RandomSource random = level.getRandom();
        BlockPos center = client.player.blockPosition();
        // порывы: ветер то усиливается, то стихает
        double gust = blizzard ? 0.55 + 0.3 * Math.sin(System.currentTimeMillis() / 1700.0) : 0.02;
        int count = blizzard ? 220 : 25;
        int range = blizzard ? 14 : 18;
        for (int i = 0; i < count; i++) {
            double x = center.getX() + random.nextInt(range * 2 + 1) - range + random.nextDouble() - gust * 8;
            double y = center.getY() + random.nextInt(8) + random.nextDouble();
            double z = center.getZ() + random.nextInt(range * 2 + 1) - range + random.nextDouble();
            if (!level.canSeeSky(BlockPos.containing(x, y, z))) continue;
            // напрямую в движок частиц: настройка «частицы: мало» на это не влияет
            client.particleEngine.createParticle(ParticleTypes.SNOWFLAKE, x, y, z, gust, -0.05, gust * 0.45);
        }
    }

    private static int drift(int x, int z, int max) {
        double n = (Math.sin(x * 0.23) + Math.cos(z * 0.19) + Math.sin((x + z) * 0.11)) / 6 + 0.5;
        return 1 + (int) Math.round(Math.max(0, Math.min(1, n)) * (max - 1));
    }
}
