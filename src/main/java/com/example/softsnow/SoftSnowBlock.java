package com.example.softsnow;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Ровный снег. В каждой четверти блока может быть свой след. */
public class SoftSnowBlock extends Block {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 1, 8);
    public static final IntegerProperty[] PRINTS = {
            IntegerProperty.create("q0", 0, 2), IntegerProperty.create("q1", 0, 2),
            IntegerProperty.create("q2", 0, 2), IntegerProperty.create("q3", 0, 2)};

    public SoftSnowBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(LEVEL, 1);
        for (IntegerProperty p : PRINTS) state = state.setValue(p, 0);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, PRINTS[0], PRINTS[1], PRINTS[2], PRINTS[3]);
    }

    // прицел и ноги проходят сквозь снег, сервер ничего не замечает
    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }
}
