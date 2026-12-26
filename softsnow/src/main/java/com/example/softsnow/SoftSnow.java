package com.example.softsnow;

import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class SoftSnow implements ClientModInitializer {
    public static Block SNOW, SHAPED;

    private static Block register(String name, Function<BlockBehaviour.Properties, Block> factory) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK,
                Identifier.fromNamespaceAndPath("softsnow", name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(BlockBehaviour.Properties.of()
                .setId(key).strength(0.1F).sound(SoundType.SNOW).replaceable().noOcclusion()));
    }

    @Override
    public void onInitializeClient() {
        Config.load();
        SNOW = register("soft_snow", SoftSnowBlock::new);
        SHAPED = register("shaped_snow", ShapedSnowBlock::new);
        BlockRenderLayerMap.putBlock(SHAPED, ChunkSectionLayer.CUTOUT);
        ColorProviderRegistry.BLOCK.register((state, view, pos, tint) ->
                view != null && pos != null ? BiomeColors.getAverageGrassColor(view, pos) : 0xFF8EB971, SHAPED);
        ClientTickEvents.END_CLIENT_TICK.register(SnowLogic::tick);
    }
}
