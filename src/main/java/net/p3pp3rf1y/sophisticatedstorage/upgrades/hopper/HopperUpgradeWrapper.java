package net.p3pp3rf1y.sophisticatedstorage.upgrades.hopper;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.upgrades.ContentsFilterLogic;
import net.p3pp3rf1y.sophisticatedcore.upgrades.FilterLogic;
import net.p3pp3rf1y.sophisticatedcore.upgrades.ITickableUpgrade;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeWrapperBase;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockBase;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageInputBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.VerticalFacing;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.BlockSide;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import org.jspecify.annotations.Nullable;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class HopperUpgradeWrapper extends UpgradeWrapperBase<HopperUpgradeWrapper, HopperUpgradeItem> implements ITickableUpgrade {

	private final Set<Direction> pullDirections = new LinkedHashSet<>();
	private final Set<Direction> pushDirections = new LinkedHashSet<>();
	private final Map<Direction, ItemHandlerHolder> handlerCache = new EnumMap<>(Direction.class);

	private final ContentsFilterLogic inputFilterLogic;
	private final TargetContentsFilterLogic outputFilterLogic;
	private long coolDownTime = 0;

	protected HopperUpgradeWrapper(IStorageWrapper storageWrapper, ItemStack upgrade, Consumer<ItemStack> upgradeSaveHandler) {
		super(storageWrapper, upgrade, upgradeSaveHandler);
		inputFilterLogic = new ContentsFilterLogic(upgrade, upgradeSaveHandler, upgradeItem.getInputFilterSlotCount(), storageWrapper::getInventoryHandler,
				storageWrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class), ModCoreDataComponents.INPUT_FILTER_ATTRIBUTES);
		outputFilterLogic = new TargetContentsFilterLogic(upgrade, upgradeSaveHandler, upgradeItem.getOutputFilterSlotCount(),
				storageWrapper::getInventoryHandler, storageWrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class),
				ModDataComponents.OUTPUT_FILTER_ATTRIBUTES);

		deserialize();
	}

	@Override
	public void tick(@Nullable Entity entity, Level level, BlockPos pos) {
		initDirections(level, pos);

		if (coolDownTime > level.getGameTime()) {
			return;
		}

		for (Direction pushDirection : pushDirections) {
			if (runOnItemHandlers(level, pos, pushDirection, this::pushItems, entity)) {
				break;
			}
		}

		for (Direction pullDirection : pullDirections) {
			if (runOnItemHandlers(level, pos, pullDirection, this::pullItems, entity)) {
				break;
			}
		}

		coolDownTime = level.getGameTime() + upgradeItem.getTransferSpeedTicks();
	}

	private void initDirections(Level level, BlockPos pos) {
		if (upgrade.has(ModDataComponents.PUSH_DIRECTIONS) || upgrade.has(ModDataComponents.PULL_DIRECTIONS)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof StorageBlockBase storageBlock) {
			Direction horizontalDirection = storageBlock.getHorizontalDirection(state);
			VerticalFacing verticalFacing = storageBlock.getVerticalFacing(state);
			pullDirections.clear();
			pushDirections.clear();
			initDirections(BlockSide.BOTTOM.toDirection(horizontalDirection, verticalFacing), BlockSide.TOP.toDirection(horizontalDirection, verticalFacing));
		} else {
			initDirections(Direction.DOWN, Direction.UP);
		}
	}

	private boolean pullItems(List<ResourceHandler<ItemResource>> fromHandlers) {
		for (ResourceHandler<ItemResource> fromHandler : fromHandlers) {
			if (moveItems(fromHandler, storageWrapper.getInventoryForUpgradeProcessing(), inputFilterLogic)) {
				return true;
			}
		}
		return false;
	}

	private boolean pushItems(List<ResourceHandler<ItemResource>> toHandlers) {
		for (ResourceHandler<ItemResource> toHandler : toHandlers) {
			outputFilterLogic.setInventory(toHandler);
			if (moveItems(storageWrapper.getInventoryForUpgradeProcessing(), toHandler, outputFilterLogic)) {
				return true;
			}
		}
		return false;
	}

	private boolean moveItems(ResourceHandler<ItemResource> fromHandler, ResourceHandler<ItemResource> toHandler, FilterLogic filterLogic) {
		for (int slot = 0; slot < fromHandler.size(); slot++) {
			ItemResource slotResource = fromHandler.getResource(slot);
			if (!slotResource.isEmpty() && filterLogic.matchesFilter(slotResource)) {
				if (!slotResource.isEmpty()) {
					try (Transaction tx = Transaction.openRoot()) {
						int maxToTransfer = Math.min(fromHandler.getAmountAsInt(slot), upgradeItem.getMaxTransferStackSize());
						int inserted = toHandler.insert(slotResource, maxToTransfer, tx);
						if (inserted > 0) {
							int extracted = fromHandler.extract(slot, slotResource, inserted, tx);
							if (extracted > 0) {
								tx.commit();
								return true;
							}
						}
					}
				}
			}
		}
		return false;
	}

	private void discardHandlerHolder(Direction direction) {
		ItemHandlerHolder previous = handlerCache.remove(direction);
		if (previous != null) {
			previous.invalidated().set(true);
		}
	}

	private ItemHandlerHolder createItemHandlerHolder(ServerLevel level, BlockPos pos, Direction direction, BlockState storageState) {
		AtomicBoolean invalidated = new AtomicBoolean(false);
		WeakReference<UpgradeHandler> upgradeHandlerRef = new WeakReference<>(storageWrapper.getUpgradeHandler());
		BooleanSupplier validityCheck = () -> {
			UpgradeHandler upgradeHandler = upgradeHandlerRef.get();
			return !invalidated.get() && upgradeHandler != null && upgradeHandler.isWrapperActive(this);
		};

		List<ItemHandlerTarget> itemHandlerTargets = new ArrayList<>();
		for (ItemHandlerLocation location : getItemHandlerLocations(level, pos, direction, storageState)) {
			BlockPos targetPos = location.controllerPos().orElse(location.adjacentPos());
			BlockCapabilityCache<ResourceHandler<ItemResource>, Direction> inputObservationCache = location.controllerPos().isPresent()
					? BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, location.adjacentPos(), direction.getOpposite(), validityCheck,
							() -> invalidated.set(true))
					: null;
			itemHandlerTargets.add(new ItemHandlerTarget(
					BlockCapabilityCache.create(Capabilities.Item.BLOCK, level, targetPos, direction.getOpposite(), validityCheck, () -> invalidated.set(true)),
					inputObservationCache, location.controllerPos().isPresent()));
		}
		return new ItemHandlerHolder(itemHandlerTargets, level, pos.immutable(), storageState, invalidated);
	}

	private List<ItemHandlerLocation> getItemHandlerLocations(Level level, BlockPos pos, Direction direction, BlockState storageState) {
		List<BlockPos> offsetPositions = storageState.getBlock() instanceof StorageBlockBase storageBlock
				? storageBlock.getNeighborPos(storageState, pos, direction)
				: List.of(pos.relative(direction));

		return offsetPositions.stream().map(offsetPos -> {
			Optional<StorageInputBlockEntity> storageInput = level.isLoaded(offsetPos)
					? level.getBlockEntity(offsetPos, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())
					: Optional.empty();
			return new ItemHandlerLocation(offsetPos, storageInput.flatMap(StorageInputBlockEntity::getControllerPos));
		}).toList();
	}

	private boolean runOnItemHandlers(Level level, BlockPos pos, Direction direction, Predicate<List<ResourceHandler<ItemResource>>> run,
			@Nullable Entity entity) {
		ItemHandlerHolder holder = getItemHandlerHolder(level, pos, direction, entity == null);
		if (holder == null) {
			return runOnAutomationEntityItemHandlers(level, pos, direction, run, entity);
		}

		List<ResourceHandler<ItemResource>> handler = holder.handlers().stream().map(ItemHandlerTarget::getCapability).filter(Objects::nonNull).toList();

		return handler.isEmpty() ? runOnAutomationEntityItemHandlers(level, pos, direction, run, entity) : run.test(handler);
	}

	private boolean runOnAutomationEntityItemHandlers(Level level, BlockPos pos, Direction direction, Predicate<List<ResourceHandler<ItemResource>>> run,
			@Nullable Entity entity) {
		BlockState storageState = level.getBlockState(pos);
		List<BlockPos> offsetPositions = entity == null && storageState.getBlock() instanceof StorageBlockBase storageBlock
				? storageBlock.getNeighborPos(storageState, pos, direction)
				: List.of(pos.relative(direction));

		List<Entity> entities = new ArrayList<>();
		for (BlockPos offsetPosition : offsetPositions) {
			entities.addAll(level.getEntities((Entity) null, new AABB(offsetPosition), e -> e != entity && EntitySelector.ENTITY_STILL_ALIVE.test(e)));
		}
		if (!entities.isEmpty()) {
			Collections.shuffle(entities);
			for (Entity e : entities) {
				ResourceHandler<ItemResource> entityCap = e.getCapability(Capabilities.Item.ENTITY_AUTOMATION, direction.getOpposite());
				if (entityCap != null) {
					return run.test(List.of(entityCap));
				}
			}
		}

		return false;
	}

	@Nullable
	private ItemHandlerHolder getItemHandlerHolder(Level level, BlockPos pos, Direction direction, boolean useCache) {
		if (useCache) {
			if (!(level instanceof ServerLevel serverLevel) || !level.isLoaded(pos) || !level.isLoaded(pos.relative(direction))) {
				discardHandlerHolder(direction);
				return null;
			}
			BlockState storageState = level.getBlockState(pos);
			ItemHandlerHolder holder = handlerCache.get(direction);
			if (holder == null || holder.invalidated().get() || holder.level() != level || !holder.storagePos().equals(pos)
					|| holder.storageState() != storageState) {
				discardHandlerHolder(direction);
				holder = createItemHandlerHolder(serverLevel, pos, direction, storageState);
				handlerCache.put(direction, holder);
			}
			return holder;
		}

		return createItemHandlerHolder((ServerLevel) level, pos, direction, level.getBlockState(pos));
	}

	public ContentsFilterLogic getInputFilterLogic() {
		return inputFilterLogic;
	}

	public ContentsFilterLogic getOutputFilterLogic() {
		return outputFilterLogic;
	}

	public boolean isPullingFrom(Direction direction) {
		return pullDirections.contains(direction);
	}

	public boolean isPushingTo(Direction direction) {
		return pushDirections.contains(direction);
	}

	public void setPullingFrom(Direction direction, boolean shouldPull) {
		if (shouldPull) {
			pullDirections.add(direction);
		} else {
			pullDirections.remove(direction);
		}
		serializePullDirections();
	}

	public void setPushingTo(Direction direction, boolean isPushing) {
		if (isPushing) {
			pushDirections.add(direction);
		} else {
			pushDirections.remove(direction);
		}
		serializePushDirections();
	}

	private void serializePullDirections() {
		upgrade.set(ModDataComponents.PULL_DIRECTIONS, Set.copyOf(pullDirections));
		save();
	}

	private void serializePushDirections() {
		upgrade.set(ModDataComponents.PUSH_DIRECTIONS, Set.copyOf(pushDirections));
		save();
	}

	public void deserialize() {
		pullDirections.clear();
		pushDirections.clear();
		Set<Direction> directions = upgrade.get(ModDataComponents.PULL_DIRECTIONS);
		if (directions != null) {
			pullDirections.addAll(directions);
		}
		directions = upgrade.get(ModDataComponents.PUSH_DIRECTIONS);
		if (directions != null) {
			pushDirections.addAll(directions);
		}
	}

	public void initDirections(Direction pushDirection, Direction pullDirection) {
		setPushingTo(pushDirection, true);
		setPullingFrom(pullDirection, true);
	}

	private static class ItemHandlerTarget {
		private final BlockCapabilityCache<ResourceHandler<ItemResource>, Direction> handlerCache;
		@Nullable
		private final BlockCapabilityCache<ResourceHandler<ItemResource>, Direction> inputObservationCache;
		private final boolean blockExtraction;
		@Nullable
		private ResourceHandler<ItemResource> noExtractHandler;

		private ItemHandlerTarget(BlockCapabilityCache<ResourceHandler<ItemResource>, Direction> handlerCache,
				@Nullable BlockCapabilityCache<ResourceHandler<ItemResource>, Direction> inputObservationCache, boolean blockExtraction) {
			this.handlerCache = handlerCache;
			this.inputObservationCache = inputObservationCache;
			this.blockExtraction = blockExtraction;
		}

		@Nullable
		private ResourceHandler<ItemResource> getCapability() {
			if (inputObservationCache != null) {
				// NeoForge requires a capability query before notifying us when the Input's controller link changes.
				inputObservationCache.getCapability();
			}
			ResourceHandler<ItemResource> itemHandler = handlerCache.getCapability();
			if (itemHandler == null) {
				return null;
			}

			if (!blockExtraction) {
				return itemHandler;
			}

			if (noExtractHandler == null) {
				noExtractHandler = new NoExtractResourceHandler(itemHandler);
			}
			return noExtractHandler;
		}
	}

	private record NoExtractResourceHandler(ResourceHandler<ItemResource> itemHandler) implements ResourceHandler<ItemResource> {
		@Override
		public int size() {
			return itemHandler.size();
		}

		@Override
		public long getAmountAsLong(int slot) {
			return itemHandler.getAmountAsLong(slot);
		}

		@Override
		public ItemResource getResource(int slot) {
			return itemHandler.getResource(slot);
		}

		@Override
		public int insert(int slot, ItemResource resource, int amount, TransactionContext transaction) {
			return itemHandler.insert(slot, resource, amount, transaction);
		}

		@Override
		public int insert(ItemResource resource, int amount, TransactionContext transaction) {
			return itemHandler.insert(resource, amount, transaction);
		}

		@Override
		public int extract(int slot, ItemResource resource, int amount, TransactionContext transaction) {
			return 0;
		}

		@Override
		public int extract(ItemResource resource, int amount, TransactionContext transaction) {
			return 0;
		}

		@Override
		public long getCapacityAsLong(int slot, ItemResource resource) {
			return itemHandler.getCapacityAsLong(slot, resource);
		}

		@Override
		public boolean isValid(int slot, ItemResource resource) {
			return itemHandler.isValid(slot, resource);
		}
	}

	private record ItemHandlerLocation(BlockPos adjacentPos, Optional<BlockPos> controllerPos) {
	}

	private record ItemHandlerHolder(List<ItemHandlerTarget> handlers, ServerLevel level, BlockPos storagePos, BlockState storageState,
			AtomicBoolean invalidated) {
	}
}
