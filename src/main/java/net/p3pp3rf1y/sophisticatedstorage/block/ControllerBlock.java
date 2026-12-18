package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.p3pp3rf1y.sophisticatedcore.controller.ControllerBlockEntityBase;
import net.p3pp3rf1y.sophisticatedcore.util.BlockBase;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageTierUpgradeItem;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class ControllerBlock extends BlockBase implements ISneakItemInteractionBlock, EntityBlock {
	public ControllerBlock(Properties properties) {
		super(properties.mapColor(MapColor.STONE).requiresCorrectToolForDrops().strength(3F, 6.0F));
		registerDefaultState(stateDefinition.any().setValue(SimpleMaterialBlockData.OPAQUE, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SimpleMaterialBlockData.OPAQUE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(SimpleMaterialBlockData.OPAQUE, SimpleMaterialBlockData.isOpaque(context.getItemInHand()));
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ControllerBlockEntity(pos, state);
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
		WorldHelper.getBlockEntity(level, pos, ControllerBlockEntityBase.class).ifPresent(ControllerBlockEntityBase::detachFromStoragesAndUnlinkBlocks);
		super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state) {
		return state.getValue(SimpleMaterialBlockData.OPAQUE) ? Shapes.block() : Shapes.empty();
	}

	@Override
	public boolean useShapeForLightOcclusion(BlockState state) {
		return true;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		SimpleMaterialBlockData.copyToBlockEntity(level, pos, stack);
		if (level.isClientSide()) {
			return;
		}
		WorldHelper.getBlockEntity(level, pos, ControllerBlockEntity.class).ifPresent(ControllerBlockEntityBase::searchAndAddBoundables);
	}

	@Override
	public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		ItemStack stack = super.getCloneItemStack(level, pos, state, includeData);
		SimpleMaterialBlockData.copyFromBlockEntity(level, pos, stack);
		return stack;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hitResult) {
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}

		WorldHelper.getBlockEntity(level, pos, ControllerBlockEntity.class).ifPresent(controller -> {
			AtomicBoolean appliedUpgrade = new AtomicBoolean(false);
			boolean isTierUpgrade = stack.getItem() instanceof StorageTierUpgradeItem;
			if (stack.getItem() instanceof StorageTierUpgradeItem storageTierUpgradeItem) {
				Component upgradeName = stack.getHoverName();
				Set<Component> failures = new LinkedHashSet<>();
				controller.getStorageTierUpgradePositions()
						.forEach(storagePos -> WorldHelper.getBlockEntity(level, storagePos, StorageBlockEntity.class).ifPresent(be -> {
							if (storageTierUpgradeItem.tryUpgradeStorage(stack, level, storagePos, be.getBlockState(), player, upgradeName,
									failures::add) == InteractionResult.SUCCESS) {
								appliedUpgrade.set(true);
							}
						}));
				StorageTierUpgradeItem.sendUpgradeFailures(player, failures);
			} else {
				controller.getStoragePositions().forEach(storagePos -> WorldHelper.getBlockEntity(level, storagePos, StorageBlockEntity.class).ifPresent(be -> {
					if (be.getBlockState().getBlock() instanceof StorageBlockBase storageBlock
							&& storageBlock.tryAddSingleUpgrade(player, be, stack).consumesAction()) {
						appliedUpgrade.set(true);
					}
				}));
			}

			if (!appliedUpgrade.get() && !isTierUpgrade) {
				controller.depositPlayerItems(player, hand);
			}
		});

		return InteractionResult.SUCCESS.heldItemTransformedTo(stack.isEmpty() ? ItemStack.EMPTY : stack);
	}

	@Override
	public boolean trySneakItemInteraction(Player player, InteractionHand hand, BlockState state, Level level, BlockPos pos, BlockHitResult hitVec,
			ItemStack itemInHand) {
		if (level.isClientSide()) {
			return false;
		}

		return WorldHelper.getBlockEntity(level, pos, ControllerBlockEntity.class).map(controller -> {
			AtomicBoolean result = new AtomicBoolean(false);
			controller.getStoragePositions().forEach(storagePos -> {
				Block block = level.getBlockState(storagePos).getBlock();
				if (block instanceof StorageBlockBase storageBlock
						&& storageBlock.tryFillUpgrades(player, hand, level, storagePos, player.getItemInHand(hand))) {
					result.set(true);
				}
			});
			return result.get();
		}).orElse(false);
	}
}
