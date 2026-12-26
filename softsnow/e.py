import json, os, glob, random
from PIL import Image, ImageFilter
J='src/main/java/com/example/softsnow/'; R='src/main/resources/'; A=R+'assets/softsnow/'
def wr(p,s):
    os.makedirs(os.path.dirname(p),exist_ok=True); open(p,'w',encoding='utf-8').write(s if isinstance(s,str) else json.dumps(s,indent=1,ensure_ascii=False))
def sub(f,a,b):
    s=open(f,encoding='utf-8').read(); assert a in s,(f,a); wr(f,s.replace(a,b,1))

# своя мягкая текстура снега (бесшовная)
random.seed(7); N=32
base=Image.new('L',(N,N)); base.putdata([random.randint(0,255) for _ in range(N*N)])
big=Image.new('L',(N*3,N*3))
for i in range(3):
    for j in range(3): big.paste(base,(i*N,j*N))
soft=list(big.filter(ImageFilter.GaussianBlur(2.2)).crop((N,N,2*N,2*N)).getdata())
lo,hi=min(soft),max(soft)
img=Image.new('RGB',(N,N))
img.putdata([(int(224+22*t),int(231+19*t),int(241+13*t)) for t in [(v-lo)/(hi-lo) for v in soft]])
os.makedirs(A+'textures/block',exist_ok=True); img.save(A+'textures/block/snow.png')

# отпечаток как на видео: тёмный прямоугольник с маленьким выступом сбоку
os.makedirs(A+'textures/particle',exist_ok=True)
pr=Image.new('RGBA',(16,16),(0,0,0,0)); px=pr.load()
for x in range(16):
    for y in range(16):
        body=2<=x<=11 and 1<=y<=14
        nub=12<=x<=14 and 4<=y<=8
        if body or nub:
            edge=body and (x==2 or y==1)
            px[x,y]=(62,72,74,235) if edge else (94,108,106,230)
pr.save(A+'textures/particle/print_right.png')
pr.transpose(Image.FLIP_LEFT_RIGHT).save(A+'textures/particle/print_left.png')
wr(A+'particles/footprint.json',{"textures":["softsnow:print_left","softsnow:print_right"]})

for f in glob.glob(A+'models/block/print_*.json'): os.remove(f)
for n in range(1,9):
    f=A+f'models/block/soft_snow_{n}.json'
    s=open(f).read().replace('minecraft:block/snow','softsnow:block/snow'); open(f,'w').write(s)
parts=[{"when":{"grass":"true"},"apply":{"model":"softsnow:block/snow_grass"}}]
parts+=[{"when":{"level":str(n)},"apply":{"model":f"softsnow:block/soft_snow_{n}"}} for n in range(1,9)]
wr(A+'blockstates/soft_snow.json',{"multipart":parts})

f=J+'SoftSnowBlock.java'
s=open(f,encoding='utf-8').read()
a=s.index('    /** 0 = нет следа'); b=s.index('    public static final BooleanProperty GRASS')
s=s[:a]+s[b:]
s=s.replace('.setValue(PRINT, 0)','').replace('builder.add(LEVEL, PRINT, GRASS)','builder.add(LEVEL, GRASS)')
wr(f,s)

f=J+'SoftSnow.java'
sub(f,'ClientTickEvents.END_CLIENT_TICK.register','''FOOTPRINT = Registry.register(BuiltInRegistries.PARTICLE_TYPE,
                Identifier.fromNamespaceAndPath("softsnow", "footprint"), FabricParticleTypes.simple());
        ParticleFactoryRegistry.getInstance().register(FOOTPRINT, FootprintParticle.Provider::new);
        ClientTickEvents.END_CLIENT_TICK.register''')
sub(f,'public static Block SNOW;','public static Block SNOW;\n    public static SimpleParticleType FOOTPRINT;')
sub(f,'import net.fabricmc.api.ClientModInitializer;','''import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;''')

wr(J+'FootprintParticle.java','''package com.example.softsnow;

import net.fabricmc.fabric.api.client.particle.v1.FabricSpriteProvider;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.RandomSource;

/** Плоский отпечаток, лежит ровно там, где наступили. */
public class FootprintParticle extends SingleQuadParticle {
    private final float yaw;

    private FootprintParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites,
                              boolean right, float yaw) {
        super(level, x, y, z, sprites.get(right ? 1 : 0, 1));
        this.yaw = yaw;
        this.quadSize = 0.13F;
        this.gravity = 0;
        this.hasPhysics = false;
        this.lifetime = Config.get().printSeconds * 20;
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) {
            remove();
        } else if (lifetime - age < 40) {
            setAlpha((lifetime - age) / 40F);
        }
    }

    @Override
    public SingleQuadParticle.FacingCameraMode getFacingCameraMode() {
        // кладём квадрат на землю и поворачиваем по направлению шага
        return (rotation, camera, partialTick) ->
                rotation.rotationY((float) Math.PI - yaw).rotateX((float) -Math.PI / 2);
    }

    @Override
    protected SingleQuadParticle.Layer getLayer() {
        return SingleQuadParticle.Layer.TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(FabricSpriteProvider sprites) {
            this.sprites = sprites;
        }

        // xSpeed: 1 = правая нога, ySpeed: направление шага в радианах
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed, RandomSource random) {
            return new FootprintParticle(level, x, y, z, sprites, xSpeed > 0, (float) ySpeed);
        }
    }
}
''')

wr(J+'SnowLogic.java','''package com.example.softsnow;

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
''')

s=open(J+'Config.java',encoding='utf-8').read()
a=s.index('    public enum Footprints'); b=s.index('    private static final Gson')
s=s[:a]+'''    public enum Prints { OFF, ME, PLAYERS, ALL }
    public enum Weather { OFF, SNOWFALL, BLIZZARD }

    public volatile int height = 2;          // 1..8 пикселей
    public volatile int radius = 32;         // 16..64 блока
    public volatile int printSeconds = 60;   // сколько держится след
    public volatile boolean drifts = false;
    public volatile boolean coldOnly = false;
    public volatile boolean underGrass = true;
    public volatile Prints prints = Prints.ME;
    public volatile Weather sky = Weather.OFF;

'''+s[b:]
a=s.index('        Config c = instance;'); b=s.index('        save();\n    }')
s=s[:a]+'''        Config c = instance;
        c.height = Math.max(1, Math.min(8, c.height));
        c.radius = Math.max(16, Math.min(64, c.radius));
        c.printSeconds = Math.max(10, Math.min(600, c.printSeconds));
        if (c.prints == null) c.prints = Prints.ME;
        if (c.sky == null) c.sky = Weather.OFF;
'''+s[b:]
wr(J+'Config.java',s)

s=open(J+'ConfigScreen.java',encoding='utf-8').read()
a=s.index('        int x = width / 2 - 110'); b=s.index('        addRenderableWidget(Button.builder(Component.literal("Готово")')
s=s[:a]+'''        int x = width / 2 - 110, y = 32;
        slider(x, y, "Высота снега", 1, 8, c.height, v -> c.height = v);
        slider(x, y += 22, "Радиус", 16, 64, c.radius, v -> c.radius = v);
        slider(x, y += 22, "След держится, сек", 10, 600, c.printSeconds, v -> c.printSeconds = v);
        toggle(x, y += 22, () -> "Следы: " + switch (c.prints) {
            case OFF -> "выкл"; case ME -> "только мои"; case PLAYERS -> "всех игроков"; case ALL -> "всех существ";
        }, () -> c.prints = Config.Prints.values()[(c.prints.ordinal() + 1) % 4]);
        toggle(x, y += 22, () -> "Форма: " + (c.drifts ? "сугробы" : "ровный"), () -> c.drifts = !c.drifts);
        toggle(x, y += 22, () -> "Падающий снег: " + switch (c.sky) {
            case OFF -> "нет"; case SNOWFALL -> "снегопад"; case BLIZZARD -> "метель";
        }, () -> c.sky = Config.Weather.values()[(c.sky.ordinal() + 1) % 3]);
        toggle(x, y += 22, () -> "Где снег: " + (c.coldOnly ? "холодные биомы" : "везде"), () -> c.coldOnly = !c.coldOnly);
        toggle(x, y += 22, () -> "Снег под травой: " + (c.underGrass ? "да" : "нет"), () -> c.underGrass = !c.underGrass);
'''+s[b:]
s=s.replace('.bounds(x, y + 32, 220, 20)','.bounds(x, y + 24, 220, 20)')
wr(J+'ConfigScreen.java',s)

p=R+'fabric.mod.json'; m=json.load(open(p,encoding='utf-8')); m['version']='1.3.0'; wr(p,m)
sub('build.gradle',"version = '1.2.0'","version = '1.3.0'")
