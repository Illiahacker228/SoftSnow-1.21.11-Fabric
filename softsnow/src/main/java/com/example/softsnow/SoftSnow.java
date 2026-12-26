package com.example.softsnow;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

public class SoftSnow implements ClientModInitializer {
    public static Block SNOW;
    public static SimpleParticleType FOOTPRINT;

    @Override
    public void onInitializeClient() {
        Config.load();
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK,
                Identifier.fromNamespaceAndPath("softsnow", "soft_snow"));
        SNOW = Registry.register(BuiltInRegistries.BLOCK, key, new SoftSnowBlock(
                BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.SNOW)
                        .strength(0.1F).sound(SoundType.SNOW).replaceable()
                        .noOcclusion().pushReaction(PushReaction.DESTROY)));
        // трава, торчащая из снега: прозрачность и цвет биома
        BlockRenderLayerMap.putBlock(SNOW, ChunkSectionLayer.CUTOUT);
        ColorProviderRegistry.BLOCK.register((state, view, pos, tint) ->
                view != null && pos != null ? BiomeColors.getAverageGrassColor(view, pos) : 0xFF8EB971, SNOW);
        FOOTPRINT = Registry.register(BuiltInRegistries.PARTICLE_TYPE,
                Identifier.fromNamespaceAndPath("softsnow", "footprint"), FabricParticleTypes.simple());
        ParticleFactoryRegistry.getInstance().register(FOOTPRINT, FootprintParticle.Provider::new);
        ClientTickEvents.END_CLIENT_TICK.register(SnowLogic::tick);
    }
}
