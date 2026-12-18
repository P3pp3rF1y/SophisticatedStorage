package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.p3pp3rf1y.sophisticatedcore.controller.ControllerBlockEntityBase;
import net.p3pp3rf1y.sophisticatedcore.inventory.CachedFailedInsertInventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.ItemStackKey;
import net.p3pp3rf1y.sophisticatedcore.util.InventoryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.VoxelOutliner;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;

import javax.annotation.Nullable;

import java.util.*;
import java.util.stream.Collectors;

public class ControllerBlockEntity extends ControllerBlockEntityBase
		implements
			ILockable,
			ICountDisplay,
			ITierDisplay,
			IUpgradeDisplay,
			IFillLevelDisplay,
			ISimpleMaterialHolder {
	private long lastDepositTime = -100;

	@Nullable
	private IItemHandler cachedFailedInsertItemHandler;
	@Nullable
	private ResourceLocation material = null;
	private boolean overlayHidden = false;
	private List<VoxelOutliner.Edge> cachedStorageEdges = null;
	private List<VoxelOutliner.Edge> cachedLinkedBlockEdges = null;
	private List<VoxelOutliner.Edge> cachedControllerEdges = null;

	public ControllerBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.CONTROLLER_BLOCK_ENTITY_TYPE.get(), pos, state);
	}

	public IFluidHandler getExternalFluidHandler(@Nullable Direction side) {
		return new ControllerFluidHandler(() -> isRemoved() || level == null || level.isClientSide
				? List.of()
				: getLoadedStorageRepresentatives().stream().filter(INativeControllerFluidStorage.class::isInstance)
						.map(INativeControllerFluidStorage.class::cast).map(INativeControllerFluidStorage::getControllerFluidHandler).flatMap(Optional::stream)
						.toList());
	}

	public void depositPlayerItems(Player player, InteractionHand hand) {
		if (getLevel() == null) {
			return;
		}
		long gameTime = getLevel().getGameTime();
		boolean doubleClick = gameTime - lastDepositTime < 10;
		lastDepositTime = gameTime;
		if (doubleClick) {
			PlayerMainInvWrapper playerInventory = new PlayerMainInvWrapper(player.getInventory());
			InventoryHelper.iterate(playerInventory, (slot, stack) -> {
				if (canDepositStack(stack)) {
					ItemStack resultStack = insertItem(stack, true, false);
					int countToExtract = stack.getCount() - resultStack.getCount();
					if (countToExtract > 0 && playerInventory.extractItem(slot, countToExtract, true).getCount() == countToExtract) {
						insertItem(playerInventory.extractItem(slot, countToExtract, false), false, false);
					}
				}
			});
			return;
		}

		ItemStack itemInHand = player.getItemInHand(hand);
		if (!itemInHand.isEmpty() && canDepositStack(itemInHand)) {
			player.setItemInHand(hand, insertItem(itemInHand, false, false));
		}
	}

	private boolean canDepositStack(ItemStack stack) {
		return !stack.isEmpty() && (hasItem(stack.getItem()) || isMemorizedItem(stack) || isFilterItem(stack.getItem()) || hasMatchingFilter(stack));
	}

	@Override
	public void toggleLock() {
		Set<ILockable> unlockedStorages = new HashSet<>();
		Set<ILockable> lockedStorages = new HashSet<>();
		getLockableStorageGroupAnchors()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, ILockable.class).ifPresent(lockable -> {
					if (lockable.isLocked()) {
						lockedStorages.add(lockable);
					} else {
						unlockedStorages.add(lockable);
					}
				}));

		if (unlockedStorages.isEmpty()) {
			lockedStorages.forEach(ILockable::toggleLock);
		} else {
			unlockedStorages.forEach(ILockable::toggleLock);
		}
	}

	@Override
	public boolean isLocked() {
		return false;
	}

	@Override
	public boolean shouldShowLock() {
		return false;
	}

	@Override
	public void toggleLockVisibility() {
		Set<ILockable> invisibleLockStorages = new HashSet<>();
		Set<ILockable> visibleLockStorages = new HashSet<>();
		getLockableStorageGroupAnchors()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, ILockable.class).ifPresent(lockable -> {
					if (lockable.isLocked()) {
						if (lockable.shouldShowLock()) {
							visibleLockStorages.add(lockable);
						} else {
							invisibleLockStorages.add(lockable);
						}
					}
				}));

		if (invisibleLockStorages.isEmpty()) {
			visibleLockStorages.forEach(ILockable::toggleLockVisibility);
		} else {
			invisibleLockStorages.forEach(ILockable::toggleLockVisibility);
		}
	}

	@Override
	public boolean shouldShowCounts() {
		return false;
	}

	@Override
	public void toggleCountVisibility() {
		Set<ICountDisplay> invisibleCountStorages = new HashSet<>();
		Set<ICountDisplay> visibleCountStorages = new HashSet<>();
		getStorageGroupAnchors()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, ICountDisplay.class).ifPresent(countDisplay -> {
					if (countDisplay.shouldShowCounts()) {
						visibleCountStorages.add(countDisplay);
					} else {
						invisibleCountStorages.add(countDisplay);
					}
				}));

		if (invisibleCountStorages.isEmpty()) {
			visibleCountStorages.forEach(ICountDisplay::toggleCountVisibility);
		} else {
			invisibleCountStorages.forEach(ICountDisplay::toggleCountVisibility);
		}
	}

	@Override
	public List<Integer> getSlotCounts() {
		return List.of();
	}

	@Override
	public boolean shouldShowTier() {
		return false;
	}

	@Override
	public void toggleTierVisiblity() {
		Set<ITierDisplay> invisibleTierStorages = new HashSet<>();
		Set<ITierDisplay> visibleTierStorages = new HashSet<>();
		getStorageGroupAnchors()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, ITierDisplay.class).ifPresent(tierDisplay -> {
					if (tierDisplay.shouldShowTier()) {
						visibleTierStorages.add(tierDisplay);
					} else {
						invisibleTierStorages.add(tierDisplay);
					}
				}));

		if (invisibleTierStorages.isEmpty()) {
			visibleTierStorages.forEach(ITierDisplay::toggleTierVisiblity);
		} else {
			invisibleTierStorages.forEach(ITierDisplay::toggleTierVisiblity);
		}
	}

	@Override
	public boolean shouldShowUpgrades() {
		return false;
	}

	@Override
	public void toggleUpgradesVisiblity() {
		Set<IUpgradeDisplay> invisibleUpgradeStorages = new HashSet<>();
		Set<IUpgradeDisplay> visibleUpgradeStorages = new HashSet<>();
		getStorageBlockPositions()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, IUpgradeDisplay.class).ifPresent(upgradeDisplay -> {
					if (upgradeDisplay.shouldShowUpgrades()) {
						visibleUpgradeStorages.add(upgradeDisplay);
					} else {
						invisibleUpgradeStorages.add(upgradeDisplay);
					}
				}));

		if (invisibleUpgradeStorages.isEmpty()) {
			visibleUpgradeStorages.forEach(IUpgradeDisplay::toggleUpgradesVisiblity);
		} else {
			invisibleUpgradeStorages.forEach(IUpgradeDisplay::toggleUpgradesVisiblity);
		}
	}

	@Override
	public boolean shouldShowFillLevels() {
		return false;
	}

	@Override
	public void toggleFillLevelVisibility() {
		Set<IFillLevelDisplay> invisibleFillLevelStorages = new HashSet<>();
		Set<IFillLevelDisplay> visibleFillLevelStorages = new HashSet<>();
		getStorageBlockPositions()
				.forEach(storagePosition -> WorldHelper.getLoadedBlockEntity(level, storagePosition, IFillLevelDisplay.class).ifPresent(fillLevelDisplay -> {
					if (fillLevelDisplay.shouldShowFillLevels()) {
						visibleFillLevelStorages.add(fillLevelDisplay);
					} else {
						invisibleFillLevelStorages.add(fillLevelDisplay);
					}
				}));

		if (invisibleFillLevelStorages.isEmpty()) {
			visibleFillLevelStorages.forEach(IFillLevelDisplay::toggleFillLevelVisibility);
		} else {
			invisibleFillLevelStorages.forEach(IFillLevelDisplay::toggleFillLevelVisibility);
		}
	}

	@Override
	public List<Float> getSlotFillLevels() {
		return List.of();
	}

	public IItemHandler getExternalItemHandler(@Nullable Direction side) {
		if (side == null) {
			return this;
		} else {
			if (cachedFailedInsertItemHandler == null) {
				cachedFailedInsertItemHandler = new CachedFailedInsertInventoryHandler<>(() -> this, () -> level != null ? level.getGameTime() : 0);
			}
			return cachedFailedInsertItemHandler;
		}
	}

	@Override
	protected int getSearchRange() {
		return Config.SERVER.controllerRange.getAsInt();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		saveSimpleMaterialData(tag);
	}

	@Override
	public void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		loadSimpleMaterialData(tag);
		cachedStorageEdges = null;
		cachedLinkedBlockEdges = null;
	}

	@Override
	public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider registries) {
		CompoundTag tag = pkt.getTag();
		if (!tag.isEmpty()) {
			loadAdditional(tag, registries);
		}
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = super.getUpdateTag(registries);
		saveSimpleMaterialData(tag);
		return tag;
	}

	@Override
	public Optional<ResourceLocation> getMaterial() {
		return Optional.ofNullable(material);
	}

	@Override
	public void setMaterial(@Nullable ResourceLocation material) {
		if (Objects.equals(this.material, material)) {
			return;
		}
		this.material = material;
		SimpleMaterialBlockData.updateOpaqueState(this, getMaterial());
		setChanged();
		WorldHelper.notifyBlockUpdate(this);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		SimpleMaterialBlockData.updateOpaqueState(this, getMaterial());
	}

	@Override
	public boolean isOverlayHidden() {
		return overlayHidden;
	}

	@Override
	public void setOverlayHidden(boolean overlayHidden) {
		if (this.overlayHidden == overlayHidden) {
			return;
		}
		this.overlayHidden = overlayHidden;
		setChanged();
		WorldHelper.notifyBlockUpdate(this);
	}

	public List<VoxelOutliner.Edge> getStorageBlockEdges() {
		if (cachedStorageEdges == null) {
			Set<BlockPos> positions = new HashSet<>();
			getStorageBlockPositions().forEach(pos -> positions.addAll(StoragePositionGroups.getGroup(level, pos).memberPositions()));
			cachedStorageEdges = VoxelOutliner.computeRenderableEdges(positions);
		}
		return cachedStorageEdges;
	}

	public Set<BlockPos> getStorageBlockPositions() {
		Set<BlockPos> positions = new HashSet<>();
		getStoragePositions().stream().filter(pos -> !getLinkedBlocks().contains(pos)).forEach(pos -> positions.addAll(getStorageMemberPositions(pos)));
		return positions;
	}

	private Set<BlockPos> getStorageGroupAnchors() {
		return StoragePositionGroups.getGroups(level, getStorageBlockPositions()).keySet();
	}

	private Set<BlockPos> getLockableStorageGroupAnchors() {
		return StoragePositionGroups.getGroups(level, getStoragePositions().stream().flatMap(pos -> getStorageMemberPositions(pos).stream()).toList()).keySet();
	}

	public Set<BlockPos> getStorageTierUpgradePositions() {
		return getStorageBlockPositions().stream()
				.filter(storagePos -> WorldHelper.getLoadedBlockEntity(level, storagePos, StorageBlockEntity.class)
						.map(storage -> !(level instanceof ServerLevel serverLevel) || storage.canUpgradeStorageTier(serverLevel)).orElse(false))
				.collect(Collectors.toSet());
	}

	public List<VoxelOutliner.Edge> getLinkedBlockEdges() {
		if (cachedLinkedBlockEdges == null) {
			cachedLinkedBlockEdges = new ArrayList<>();
			getLinkedBlocks().forEach(linkedPos -> cachedLinkedBlockEdges.addAll(VoxelOutliner.computeShapeRenderableEdges(level, List.of(linkedPos))));
		}
		return cachedLinkedBlockEdges;
	}

	public List<VoxelOutliner.Edge> getControllerEdges() {
		if (cachedControllerEdges == null) {
			cachedControllerEdges = VoxelOutliner.computeRenderableEdges(List.of(worldPosition));
		}
		return cachedControllerEdges;
	}

	public List<BlockPos> getStackStorages(ItemStackKey stackKey) {
		List<BlockPos> result = new ArrayList<>();
		result.addAll(stackStorages.getOrDefault(stackKey, Collections.emptySet()));
		result.addAll(memorizedStackStorages.getOrDefault(stackKey.hashCode(), Collections.emptySet()));
		return result;
	}

	public List<BlockPos> getHighlightStoragePositions(Collection<BlockPos> storagePositions) {
		return storagePositions.stream().flatMap(storagePos -> getStorageMemberPositions(storagePos).stream()).distinct().toList();
	}

	public List<BlockPos> getItemStorages(ItemStackKey stackKey) {
		Set<BlockPos> positions = new HashSet<>();
		Item item = stackKey.getStack().getItem();
		if (itemStackKeys.containsKey(item)) {
			itemStackKeys.get(item).forEach(sk -> {
				if (sk.equals(stackKey)) {
					return;
				}
				if (stackStorages.containsKey(sk)) {
					positions.addAll(stackStorages.get(sk));
				}
			});
		}
		positions.addAll(memorizedItemStorages.getOrDefault(item, Collections.emptySet()));
		positions.addAll(filterItemStorages.getOrDefault(item, Collections.emptySet()));
		getStackStorages(stackKey).forEach(positions::remove);
		return new ArrayList<>(positions);
	}

	public List<BlockPos> getEmptyTargetSlotStorages(ItemStackKey stackKey) {
		Set<BlockPos> positions = new HashSet<>(emptySlotsStorages);
		getStackStorages(stackKey).forEach(positions::remove);
		getItemStorages(stackKey).forEach(positions::remove);
		ItemStack copy = stackKey.getStack().copyWithCount(1);
		positions.removeIf(p -> !insertIntoStorage(p, copy, true).isEmpty());
		return new ArrayList<>(positions);
	}
}
