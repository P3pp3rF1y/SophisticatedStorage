package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.common.world.AuxiliaryLightManager;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.*;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.upgrades.ITickableUpgrade;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.TankContainerMenu;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class TankBlockEntity extends StorageBlockEntity implements INativeControllerFluidStorage {
	private static final String PRIMARY_OFFSET_TAG = "tankPrimaryOffset";
	private static final String PRIMARY_POS_TAG = "tankPrimary";
	private static final String HEIGHT_TAG = "tankHeight";
	private static final String PACKED_TAG = "tankPacked";
	private static final String CONTENTS_TAG = "tankContents";
	private static final String SHARED_CONTENTS_TAG = "tankSharedContents";
	private static final String CARRIER_TAG = "tankCarrier";
	private static final String REVISION_TAG = "tankRevision";
	private static final String PRIMARY_ENDPOINT_TAG = "tankPrimaryEndpoint";
	private static final TankLinkedStorageEndpointAdapter ENDPOINT_ADAPTER = new TankLinkedStorageEndpointAdapter();
	@Nullable
	private BlockPos primaryOffset;
	private int height = 1;
	private int movingRenderCapacity = -1;
	private boolean packed;
	private boolean suppressRemoval;
	private boolean creativePlayerRemoval;
	private boolean unloaded;
	private boolean fluidReady;
	private final SophisticatedOpenersCounter openers = new SophisticatedOpenersCounter() {
		@Override
		protected void onOpen(Level level, BlockPos pos, BlockState state) {
		}
		@Override
		protected void onClose(Level level, BlockPos pos, BlockState state) {
		}
		@Override
		protected void openerCountChanged(Level level, BlockPos pos, BlockState state, int before, int after) {
		}
		@Override
		public boolean isOwnContainer(Player player) {
			return player.containerMenu instanceof TankContainerMenu menu && menu.getStorageBlockEntity() == TankBlockEntity.this;
		}
	};
	public TankBlockEntity(BlockPos pos, BlockState state) {
		super(pos, state, ModBlocks.TANK_BLOCK_ENTITY_TYPE.get());
	}
	TankStorageWrapper createTankStorageWrapper() {
		return new TankStorageWrapper(this::setChanged, this::synchronize, this::getTier, () -> height, this::isLocked) {
			@Override
			protected void onUpgradeRefresh() {
				if (canRefreshUpgrades() && isPrimary()) {
					synchronize();
				}
			}
			@Override
			public String getStorageType() {
				return STORAGE_TYPE;
			}
			@Override
			public Component getDisplayName() {
				return TankBlockEntity.this.getDisplayName();
			}
			@Override
			public ItemStack getWrappedStorageStack() {
				return new ItemStack(getBlockState().getBlock());
			}
		};
	}
	public TankTier getTier() {
		return ((TankBlock) getBlockState().getBlock()).getTier();
	}
	@Override
	public boolean isLinkedStorageCandidate() {
		return isPrimary() && !packed;
	}
	@Override
	public ILinkedStorageBlockEndpoint getLinkedStorageInteractionTarget() {
		return getPrimary().orElse(this);
	}
	@Override
	public ILinkedStorageEndpointAdapter<ILinkedStorageBlockEndpoint> getLinkedStorageBlockEndpointAdapter() {
		return ENDPOINT_ADAPTER;
	}
	public CompoundTag createTankCarrier() {
		CompoundTag carrier = TankLinkedStorageHostWrapper.carrier(getTier(), height, getDisplayName(), isLocked());
		carrier.put("renderInfo",
				RenderData.CODEC.encodeStart(StorageLinkedStorageVirtualCarrier.serializationOps(level == null ? null : level.registryAccess()),
						getStorageWrapper().getRenderDataHandler().getData()).getOrThrow());
		return carrier;
	}
	private void updateLinkedCarrier() {
		LinkedStorageEndpointData endpoint = getLinkedStorageEndpointData();
		if (level instanceof ServerLevel server && endpoint != null) {
			LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(server).manager();
			if (manager.updatePrimaryHostDescriptor(endpoint.groupId(), endpoint.endpointId(),
					new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID, createTankCarrier()))) {
				manager.resolveVirtualHost(endpoint.groupId()).filter(TankLinkedStorageHostWrapper.class::isInstance)
						.map(TankLinkedStorageHostWrapper.class::cast)
						.ifPresent(host -> host.changeSize(0, getTier().upgradeSlots() - host.getUpgradeHandler().size()));
			}
		}
	}
	@Override
	public boolean hasStorageData() {
		return isPrimary() && !packed;
	}
	@Override
	public BlockPos getControlledStorageBlockPos() {
		return getPrimaryPos();
	}
	@Override
	public Optional<IStorageFluidHandler> getControllerFluidHandler() {
		return isPrimary() ? Optional.ofNullable(getExternalFluidHandler(null)) : Optional.empty();
	}
	public boolean isPrimary() {
		return primaryOffset == null;
	}
	private BlockPos getPrimaryPos() {
		return primaryOffset == null ? worldPosition : worldPosition.offset(primaryOffset);
	}
	public Optional<TankBlockEntity> getPrimary() {
		if (isPrimary()) {
			return Optional.of(this);
		}
		BlockPos primaryPos = getPrimaryPos();
		if (level == null || !level.hasChunkAt(primaryPos)) {
			return Optional.empty();
		}
		return WorldHelper.getBlockEntity(level, primaryPos, TankBlockEntity.class)
				.filter(primary -> primary.isPrimary() && primary.getTier() == getTier() && worldPosition.getX() == primary.worldPosition.getX()
						&& worldPosition.getZ() == primary.worldPosition.getZ() && worldPosition.getY() > primary.worldPosition.getY()
						&& worldPosition.getY() < primary.worldPosition.getY() + primary.height);
	}
	@Override
	public TankStorageWrapper getStorageWrapper() {
		return getPrimary().filter(primary -> primary != this).map(TankBlockEntity::getStorageWrapper).orElseGet(this::getLocalWrapper);
	}
	private TankStorageWrapper getLocalWrapper() {
		return (TankStorageWrapper) super.getStorageWrapper();
	}
	public int getHeight() {
		return getPrimary().map(primary -> primary.height).orElse(1);
	}
	public boolean isPacked() {
		return getPrimary().map(primary -> primary.packed).orElse(true);
	}
	public boolean canExtendWith(ItemStack stack) {
		return getMergedContents(stack).isPresent();
	}
	public void extendWith(ItemStack stack) {
		TankItemContents.Contents merged = getMergedContents(stack).orElseThrow();
		configureGroup(height + stack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1));
		if (getLinkedStorageEndpointData() == null) {
			getLocalWrapper().applyPartition(merged);
		}
	}
	public void joinAbove() {
		if (level == null || !isPrimary()) {
			return;
		}
		WorldHelper.getBlockEntity(level, worldPosition.above(height), TankBlockEntity.class).filter(TankBlockEntity::isPrimary)
				.filter(upper -> !upper.isPacked() && upper.getBlockState().is(getBlockState().getBlock())).ifPresent(upper -> {
					ItemStack contents = upper.createPackedStack();
					if (canExtendWith(contents)) {
						extendWith(contents);
					}
				});
	}
	private Optional<TankItemContents.Contents> getMergedContents(ItemStack stack) {
		if (!isPrimary() || packed || height + stack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1) > TankTier.MAX_HEIGHT
				|| !stack.is(getBlockState().getBlock().asItem()) || stack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)) {
			return Optional.empty();
		}
		TankItemStorageWrapper incoming = new TankItemStorageWrapper(stack.copyWithCount(1));
		FluidStack incomingFluid = incoming.getTankFluidHandler().getFluidInTank(0);
		List<ItemStack> incomingUpgrades = getUpgradeStacks(incoming);
		boolean incomingHasUpgrades = incomingUpgrades.stream().anyMatch(upgrade -> !upgrade.isEmpty());
		if (getLinkedStorageEndpointData() != null) {
			return incomingFluid.isEmpty() && !incomingHasUpgrades && !incoming.hasContainerItems()
					? Optional.of(getLocalWrapper().partitionContents(FluidStack.EMPTY, List.of(), true))
					: Optional.empty();
		}
		TankStorageWrapper storage = getLocalWrapper();
		if (storage.hasContainerItems() && incoming.hasContainerItems()) {
			return Optional.empty();
		}
		List<ItemStack> existingUpgrades = getUpgradeStacks(storage);
		if (incomingHasUpgrades && existingUpgrades.stream().anyMatch(upgrade -> !upgrade.isEmpty())) {
			return Optional.empty();
		}
		FluidStack existingFluid = storage.getTankFluidHandler().getFluidInTank(0);
		if (!incomingFluid.isEmpty() && !storage.getFluidAccess(this::isLocked, false).isValid(0, FluidResource.of(incomingFluid))) {
			return Optional.empty();
		}
		int combinedHeight = height + stack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1);
		double multiplier = incomingHasUpgrades ? incoming.getStackMultiplier() : storage.getStackMultiplier();
		long amount = (long) existingFluid.getAmount() + incomingFluid.getAmount();
		if (amount > getTier().capacity(combinedHeight, multiplier)) {
			return Optional.empty();
		}
		FluidStack merged = (existingFluid.isEmpty() ? incomingFluid : existingFluid).copyWithAmount((int) amount);
		TankItemContents.Contents partition = storage.partitionContents(merged, incomingHasUpgrades ? incomingUpgrades : existingUpgrades, true);
		return Optional.of(incoming.hasContainerItems()
				? new TankItemContents.Contents(partition.fluid(), partition.upgrades(), TankItemContents.read(stack).containers(), partition.upgradeSlots(),
						partition.sortBy(), partition.remembered())
				: partition);
	}
	private static List<ItemStack> getUpgradeStacks(TankStorageWrapper storage) {
		List<ItemStack> upgrades = new ArrayList<>();
		for (int slot = 0; slot < storage.getUpgradeHandler().size(); slot++) {
			upgrades.add(storage.getUpgradeHandler().getStackInSlot(slot).copy());
		}
		return upgrades;
	}
	@Override
	public boolean isLocked() {
		return isPrimary() ? super.isLocked() : getPrimary().map(TankBlockEntity::isLocked).orElse(true);
	}
	@Override
	public boolean shouldShowLock() {
		return isPrimary() ? super.shouldShowLock() : getPrimary().map(TankBlockEntity::shouldShowLock).orElse(false);
	}
	@Override
	public boolean shouldShowTier() {
		return isPrimary() ? super.shouldShowTier() : getPrimary().map(TankBlockEntity::shouldShowTier).orElse(false);
	}
	@Override
	public boolean shouldShowUpgrades() {
		return isPrimary() ? super.shouldShowUpgrades() : getPrimary().map(TankBlockEntity::shouldShowUpgrades).orElse(false);
	}
	@Override
	public void toggleLockVisibility() {
		if (isPrimary()) {
			super.toggleLockVisibility();
		} else {
			getPrimary().ifPresent(TankBlockEntity::toggleLockVisibility);
		}
	}
	@Override
	public void toggleTierVisiblity() {
		if (isPrimary()) {
			super.toggleTierVisiblity();
			updateGroupModelStates();
		} else {
			getPrimary().ifPresent(TankBlockEntity::toggleTierVisiblity);
		}
	}
	@Override
	public void toggleUpgradesVisiblity() {
		if (isPrimary()) {
			super.toggleUpgradesVisiblity();
		} else {
			getPrimary().ifPresent(TankBlockEntity::toggleUpgradesVisiblity);
		}
	}
	@Override
	public void toggleLock() {
		if (!isPrimary()) {
			getPrimary().ifPresent(TankBlockEntity::toggleLock);
			return;
		}
		if (!packed && level instanceof ServerLevel && !isSecondaryLinkedStorageEndpoint(level)
				&& getLocalWrapper().getLinkedStorage().orElse(null) instanceof TankLinkedStorageHostWrapper host) {
			host.installPrimaryLock(!isLocked());
		}
		super.toggleLock();
		if (level instanceof ServerLevel) {
			getStorageWrapper().updateFluidLock(isLocked());
		}
		updateLinkedCarrier();
	}
	private void updateGroupModelStates() {
		if (level != null && !level.isClientSide()) {
			for (int index = 0; index < height; index++) {
				WorldHelper.getBlockEntity(level, worldPosition.above(index), TankBlockEntity.class)
						.ifPresent(segment -> segment.setModelState(shouldShowTier(), packed));
			}
		}
	}
	private void setModelState(boolean showTier, boolean packed) {
		BlockState state = getBlockState().setValue(TankBlock.SHOW_TIER, showTier).setValue(TankBlock.PACKED, packed);
		if (level != null && !level.isClientSide() && state != getBlockState()) {
			level.setBlock(worldPosition, state, Block.UPDATE_CLIENTS);
		}
	}
	public void pack() {
		getPrimary().ifPresent(primary -> {
			primary.packed = true;
			primary.updateGroupModelStates();
			primary.removeFromController();
			primary.invalidateGroup();
		});
	}
	public void configureGroup(int newHeight) {
		TankTier.validateHeight(newHeight);
		if (level == null) {
			throw new IllegalStateException("Cannot configure a tank before it has a level");
		}
		List<TankBlockEntity> segments = new ArrayList<>(newHeight);
		for (int index = 0; index < newHeight; index++) {
			segments.add(WorldHelper.getBlockEntity(level, worldPosition.above(index), TankBlockEntity.class).orElseThrow());
		}
		for (int index = 0; index < newHeight; index++) {
			TankBlockEntity segment = segments.get(index);
			segment.primaryOffset = normalizePrimaryOffset(worldPosition.subtract(segment.worldPosition));
			segment.height = index == 0 ? newHeight : 1;
		}
		for (int index = 0; index < newHeight; index++) {
			TankBlockEntity segment = segments.get(index);
			segment.removeFromController();
			if (index > 0) {
				segment.getLocalWrapper().clearCanonicalStorageData();
			}
		}
		for (int index = 0; index < newHeight; index++) {
			TankBlockEntity segment = segments.get(index);
			level.setBlock(segment.worldPosition, segment.getBlockState().setValue(TankBlock.FACING, getBlockState().getValue(TankBlock.FACING))
					.setValue(TankBlock.FORM, TankForm.at(index, newHeight)).setValue(TankBlock.SHOW_TIER, shouldShowTier()).setValue(TankBlock.PACKED, packed),
					Block.UPDATE_CLIENTS);
			segment.invalidateCapabilities();
			segment.setChanged();
			segment.synchronize();
		}
		updateLinkedCarrier();
		reregisterWithController();
	}

	@Override
	public void unregisterControllerListeners() {
		TankStorageWrapper wrapper = getLocalWrapper();
		wrapper.getInventoryForInputOutput().unregisterStackKeyListeners();
		wrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class).unregisterListeners();
		wrapper.getInventoryHandler().unregisterFilterItemsChangeListener();
	}

	public boolean canChangeTier(TankTier target) {
		if (!isPrimary() || packed || level == null || level.isClientSide() || isSecondaryLinkedStorageEndpoint(level)) {
			return false;
		}
		TankStorageWrapper wrapper = getStorageWrapper();
		if (wrapper.getTankFluidHandler().getFluidInTank(0).getAmount() > target.capacity(height, wrapper.getStackMultiplier())) {
			return false;
		}
		for (int slot = target.upgradeSlots(); slot < wrapper.getUpgradeHandler().size(); slot++) {
			if (!wrapper.getUpgradeHandler().getStackInSlot(slot).isEmpty()) {
				return false;
			}
		}
		return true;
	}
	public boolean changeTier(TankBlock target) {
		if (!canChangeTier(target.getTier())) {
			return false;
		}
		List<TankBlockEntity> segments = new ArrayList<>();
		List<CompoundTag> saved = new ArrayList<>();
		for (int index = 0; index < height; index++) {
			TankBlockEntity segment = WorldHelper.getBlockEntity(level, worldPosition.above(index), TankBlockEntity.class).orElse(null);
			if (segment == null || segment.getTier() != getTier()) {
				return false;
			}
			saved.add(segment.saveWithFullMetadata(level.registryAccess()));
			segments.add(segment);
		}
		ItemStack endpointStack = createPackedStack();
		closeMenusForThisBlock();
		int physicalHeight = height;
		for (TankBlockEntity segment : segments) {
			segment.suppressTransactionalRemoval();
		}
		for (int index = 0; index < physicalHeight; index++) {
			BlockPos pos = worldPosition.above(index);
			BlockState state = target.defaultBlockState().setValue(TankBlock.FACING, segments.get(index).getBlockState().getValue(TankBlock.FACING))
					.setValue(TankBlock.FORM, TankForm.at(index, physicalHeight));
			level.setBlock(pos, state, Block.UPDATE_CLIENTS);
			WorldHelper.getBlockEntity(level, pos, TankBlockEntity.class).orElseThrow()
					.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.get(index)));
		}
		TankBlockEntity primary = WorldHelper.getBlockEntity(level, worldPosition, TankBlockEntity.class).orElseThrow();
		if (primary.getLinkedStorageEndpointData() != null && level instanceof ServerLevel server) {
			primary.restoreLinkedStorageEndpoint(server, endpointStack);
		} else {
			primary.getLocalWrapper().changeSize(0, target.getTier().upgradeSlots() - primary.getLocalWrapper().getUpgradeHandler().size());
		}
		primary.configureGroup(physicalHeight);
		for (int index = 0; index < physicalHeight; index++) {
			level.updateNeighborsAt(worldPosition.above(index), target);
		}
		return true;
	}
	private void invalidateGroup() {
		if (level == null) {
			return;
		}
		for (int index = 0; index < height; index++) {
			WorldHelper.getBlockEntity(level, worldPosition.above(index), TankBlockEntity.class).ifPresent(segment -> {
				segment.invalidateCapabilities();
				segment.setChanged();
				segment.synchronize();
			});
		}
	}
	private void synchronize() {
		if (level != null && !level.isClientSide()) {
			WorldHelper.notifyBlockUpdate(this);
		}
	}
	@Override
	public @Nullable IStorageFluidHandler getExternalFluidHandler(@Nullable Direction side) {
		return getLiveFluidHandlers().isEmpty() ? null : new ControllerFluidHandler(this::getLiveFluidHandlers);
	}
	private List<IStorageFluidHandler> getLiveFluidHandlers() {
		return getLiveFluidAccess(false, true).map(List::of).orElseGet(List::of);
	}

	public Optional<IStorageFluidHandler> getLiveFluidAccess(boolean playerInsertion) {
		return getLiveFluidAccess(playerInsertion, false);
	}

	private Optional<IStorageFluidHandler> getLiveFluidAccess(boolean playerInsertion, boolean requireReady) {
		if (level == null || isRemoved() || unloaded || requireReady && !fluidReady) {
			return Optional.empty();
		}
		return getPrimary().filter(primary -> !primary.isRemoved() && !primary.unloaded && !primary.packed && (!requireReady || primary.fluidReady))
				.map(primary -> primary.getStorageWrapper().getFluidAccess(primary::isLocked, playerInsertion));
	}

	@Override
	public void setLevel(Level level) {
		boolean newAttachment = getLevel() != level;
		super.setLevel(level);
		if (!newAttachment) {
			return;
		}
		fluidReady = false;
		if (!(level instanceof ServerLevel serverLevel) || !isPrimary()) {
			return;
		}
		LinkedStorageEndpointData endpoint = getLinkedStorageEndpointData();
		if (endpoint != null && installTankHost(serverLevel, endpoint) == null) {
			getLocalWrapper().installEmptyPartition();
		}
	}

	@Override
	public void onLoad() {
		unloaded = false;
		Level attachment = level;
		boolean publishLocalMemory = attachment instanceof ServerLevel && getLinkedStorageEndpointData() == null && isPrimary() && isLocked()
				&& getLocalWrapper().seedMissingFluidMemory();
		super.onLoad();
		if (publishLocalMemory) {
			setChanged();
			synchronize();
		}
		getPrimary().ifPresent(primary -> setModelState(primary.shouldShowTier(), primary.packed));
		updateFluidLighting();
		if (fluidReady || attachment == null || level != attachment || isRemoved() || unloaded) {
			return;
		}
		fluidReady = true;
		invalidateCapabilities();
		if (fluidReady && level == attachment && !isRemoved() && !unloaded && isPrimary() && attachment.hasChunkAt(worldPosition)) {
			for (int index = 1; index < height; index++) {
				BlockPos upperPos = worldPosition.above(index);
				WorldHelper.getBlockEntity(attachment, upperPos, TankBlockEntity.class)
						.filter(segment -> segment.fluidReady && segment.getPrimary().orElse(null) == this)
						.ifPresent(segment -> attachment.invalidateCapabilities(upperPos));
			}
		}
	}

	@Override
	void onServerLinkedStorageLoad(ServerLevel serverLevel, LinkedStorageEndpointData endpoint) {
		bindLinkedStorage(serverLevel, endpoint);
	}

	@Override
	boolean bindLinkedStorage(ServerLevel serverLevel, LinkedStorageEndpointData endpoint) {
		TankBinding binding = installTankBinding(serverLevel, endpoint);
		if (binding == null) {
			clearLinkedStorage();
			return false;
		}
		publishTankBinding(serverLevel, binding);
		return true;
	}

	@Nullable
	private TankBinding installTankBinding(ServerLevel serverLevel, LinkedStorageEndpointData endpoint) {
		TankLinkedStorageHostWrapper host = installTankHost(serverLevel, endpoint);
		return host == null ? null : new TankBinding(endpoint, host, isLocked() && host.seedMissingFluidMemory());
	}

	@Nullable
	private TankLinkedStorageHostWrapper installTankHost(ServerLevel serverLevel, LinkedStorageEndpointData endpoint) {
		if (!isLinkedStorageCandidate()) {
			return null;
		}
		LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(serverLevel).manager();
		TankLinkedStorageHostWrapper host = manager.resolveVirtualHost(endpoint, false).filter(TankLinkedStorageHostWrapper.class::isInstance)
				.map(TankLinkedStorageHostWrapper.class::cast).orElse(null);
		if (host == null) {
			return null;
		}
		getLocalWrapper().installEmptyPartition();
		LinkedStorageEndpointRole role = getEndpointRole(manager, endpoint);
		installLinkedStorageBinding(endpoint, host, role);
		if (role == LinkedStorageEndpointRole.PRIMARY) {
			host.installPrimaryLock(isLocked());
		}
		return host;
	}

	private void publishTankBinding(ServerLevel serverLevel, TankBinding binding) {
		LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(serverLevel).manager();
		LinkedStorageEndpointData endpoint = binding.endpoint();
		if (manager.isPrimaryEndpoint(endpoint.groupId(), endpoint.endpointId())) {
			manager.updatePrimaryHostDescriptor(endpoint.groupId(), endpoint.endpointId(),
					new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID, binding.host().getVirtualCarrierSnapshot().orElseThrow()));
		}
		closeMenusForThisBlock();
		if (binding.memorySeeded()) {
			binding.host().publishFluidMemoryMigration();
		}
		getLocalWrapper().publishLinkedStorage();
		finishLinkedStorageBinding(serverLevel, manager, endpoint);
	}

	private record TankBinding(LinkedStorageEndpointData endpoint, TankLinkedStorageHostWrapper host, boolean memorySeeded) {
	}
	@Override
	public void clearContent() {
		TankStorageWrapper wrapper = getStorageWrapper();
		try (Transaction tx = Transaction.openRoot()) {
			TankFluidHandler fluid = wrapper.getTankFluidHandler();
			fluid.extract(0, fluid.getResource(0), Integer.MAX_VALUE, tx, true);
			tx.commit();
		}
		wrapper.removeContainerItems();
		super.clearContent();
	}
	private void updateFluidLighting() {
		if (level == null || !isPrimary() || isRemoved() || unloaded) {
			return;
		}
		TankStorageWrapper storage = getStorageWrapper();
		FluidStack fluid = storage.getTankFluidHandler().getFluidInTank(0);
		int emission = packed || fluid.isEmpty() ? 0 : fluid.getFluidType().getLightLevel(fluid);
		int capacity = storage.getCapacity();
		boolean changed = false;
		for (int index = 0; index < height; index++) {
			BlockPos pos = worldPosition.above(index);
			AuxiliaryLightManager lights = level.getAuxLightManager(pos);
			if (lights != null) {
				boolean occupied = emission > 0 && TankFluidPartition
						.split(height, index, capacity, Math.min(capacity, fluid.getAmount()), fluid.getFluidType().isLighterThanAir()).dropped() > 0;
				int value = occupied ? emission : 0;
				if (lights.getLightAt(pos) != value) {
					lights.setLightAt(pos, value);
					changed = true;
				}
			}
		}
		if (changed) {
			synchronize();
		}
	}
	public void suppressTransactionalRemoval() {
		suppressRemoval = true;
		setBeingUpgraded(true);
	}
	@Override
	public void onChunkUnloaded() {
		unloaded = true;
		fluidReady = false;
		super.onChunkUnloaded();
	}
	private Optional<TankSplitPlan> splitPlan(BlockPos brokenPos) {
		TankStorageWrapper wrapper = getLocalWrapper();
		FluidStack fluid = wrapper.getTankFluidHandler().getFluidInTank(0);
		return TankSplitPlan.create(getTier(), height, brokenPos.getY() - worldPosition.getY(), wrapper.getCapacity(), fluid.getAmount(),
				!fluid.isEmpty() && fluid.getFluidType().isLighterThanAir(), getUpgradeStacks(wrapper));
	}
	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		onSegmentRemoved();
		super.preRemoveSideEffects(pos, state);
	}
	public void onSegmentRemoved() {
		if (suppressRemoval || level == null || level.isClientSide()) {
			return;
		}
		getPrimary().ifPresent(primary -> primary.removeSegment(worldPosition, creativePlayerRemoval));
	}
	void setCreativePlayerRemoval(boolean creative) {
		creativePlayerRemoval = creative;
	}
	private void removeSegment(BlockPos brokenPos, boolean creative) {
		closeMenusForThisBlock();
		if (packed || getLinkedStorageEndpointData() != null && (brokenPos.equals(worldPosition) || !isSecondaryLinkedStorageEndpoint(level))) {
			removeGroupWithDrop(brokenPos, creative, packed);
			return;
		}
		if (getLinkedStorageEndpointData() != null) {
			if (Config.COMMON.dropPacked.get()) {
				removeGroupWithDrop(brokenPos, creative, true);
			} else {
				removeLinkedSegment(brokenPos, creative);
			}
			return;
		}
		Optional<TankSplitPlan> plan = splitPlan(brokenPos);
		if (plan.isEmpty()) {
			removeGroupWithDrop(brokenPos, creative, false);
			return;
		}
		if (Config.COMMON.dropPacked.get() && (height > 1 || !plan.get().ejectedUpgrades().isEmpty() || getLocalWrapper().hasContainerItems())) {
			removeGroupWithDrop(brokenPos, creative, true);
		} else {
			splitUnlinkedGroup(brokenPos, creative, plan.get());
		}
	}

	private void removeGroupWithDrop(BlockPos brokenPos, boolean creative, boolean packDrop) {
		if (creative && getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty()) {
			removeEmptyCreativeGroup(brokenPos);
			return;
		}
		ItemStack drop = createPackedStack();
		if (packDrop) {
			drop.set(ModDataComponents.PACKED, true);
		}
		TankItemContents.prepareDrop(drop);
		removeWholeGroup();
		Block.popResource(level, brokenPos, drop);
	}
	private void removeLinkedSegment(BlockPos brokenPos, boolean creative) {
		int index = brokenPos.getY() - worldPosition.getY();
		int upperHeight = height - index - 1;
		configureGroup(index);
		if (upperHeight > 0) {
			WorldHelper.getBlockEntity(level, brokenPos.above(), TankBlockEntity.class).orElseThrow().configureGroup(upperHeight);
		}
		if (!creative) {
			Block.popResource(level, brokenPos, new ItemStack(getBlockState().getBlock()));
		}
	}
	private void splitUnlinkedGroup(BlockPos brokenPos, boolean creative, TankSplitPlan plan) {
		int index = brokenPos.getY() - worldPosition.getY();
		int upperHeight = height - index - 1;
		TankStorageWrapper wrapper = getLocalWrapper();
		List<ItemStack> ejectedContainers = index == 0 ? wrapper.removeContainerItems() : List.of();
		FluidStack fluid = wrapper.getTankFluidHandler().getFluidInTank(0);
		TankItemContents.Contents lower = wrapper.partitionContents(fluid.copyWithAmount(plan.fluid().lower()), plan.lowerUpgrades(), true);
		TankItemContents.Contents upper = wrapper.partitionContents(fluid.copyWithAmount(plan.fluid().upper()), plan.upperUpgrades(), false);
		ItemStack drop = new ItemStack(getBlockState().getBlock());
		TankItemContents.write(drop, wrapper.partitionContents(fluid.copyWithAmount(plan.fluid().dropped()), plan.droppedUpgrades(), false));
		if (index > 0) {
			configureGroup(index);
			wrapper.applyPartition(lower);
		}
		if (upperHeight > 0) {
			TankBlockEntity upperPrimary = WorldHelper.getBlockEntity(level, brokenPos.above(), TankBlockEntity.class).orElseThrow();
			upperPrimary.configureGroup(upperHeight);
			upperPrimary.getLocalWrapper().applyPartition(upper);
		}
		if (!creative || plan.fluid().dropped() > 0) {
			Block.popResource(level, brokenPos, drop);
		}
		plan.ejectedUpgrades().forEach(upgrade -> Block.popResource(level, brokenPos, upgrade));
		ejectedContainers.forEach(container -> Block.popResource(level, brokenPos, container));
	}
	private void removeEmptyCreativeGroup(BlockPos brokenPos) {
		LinkedStorageEndpointData endpoint = getLinkedStorageEndpointData();
		List<ItemStack> upgrades = new ArrayList<>();
		if (endpoint == null || !isSecondaryLinkedStorageEndpoint(level)) {
			TankStorageWrapper wrapper = getStorageWrapper();
			upgrades.addAll(wrapper.removeContainerItems());
			for (ItemStack upgrade : getUpgradeStacks(wrapper)) {
				if (!upgrade.isEmpty()) {
					upgrades.add(upgrade);
				}
			}
			if (endpoint != null) {
				wrapper.applyPartition(wrapper.partitionContents(FluidStack.EMPTY, List.of(), true));
			}
		}
		removeWholeGroup();
		if (endpoint != null && level instanceof ServerLevel server) {
			LinkedStorageGroupsSavedData.get(server).manager().discardEndpoint(endpoint.groupId(), endpoint.endpointId());
		}
		upgrades.forEach(upgrade -> Block.popResource(level, brokenPos, upgrade));
	}
	private void removeWholeGroup() {
		List<TankBlockEntity> segments = new ArrayList<>();
		for (int index = 0; index < height; index++) {
			WorldHelper.getBlockEntity(level, worldPosition.above(index), TankBlockEntity.class).ifPresent(segment -> {
				segment.suppressRemoval = true;
				segments.add(segment);
			});
		}
		try {
			for (TankBlockEntity segment : segments) {
				if (level.getBlockState(segment.worldPosition).getBlock() instanceof TankBlock) {
					level.removeBlock(segment.worldPosition, false);
				}
			}
		} finally {
			segments.forEach(segment -> segment.suppressRemoval = false);
		}
	}
	public ItemStack createPackedStack() {
		ItemStack stack = new ItemStack(getBlockState().getBlock());
		stack.set(ModDataComponents.TANK_HEIGHT, height);
		if (packed) {
			stack.set(ModDataComponents.PACKED, true);
		}
		if (getLinkedStorageEndpointData() == null) {
			TankItemContents.write(stack,
					getLocalWrapper().partitionContents(getLocalWrapper().getTankFluidHandler().getFluidInTank(0), getUpgradeStacks(getLocalWrapper()), true));
			getLocalWrapper().getContentsUuid().ifPresent(uuid -> stack.set(ModCoreDataComponents.STORAGE_UUID, uuid));
		} else {
			copyLinkedStorageEndpointTo(stack);
		}
		if (getCustomName() != null) {
			stack.set(DataComponents.CUSTOM_NAME, getDisplayName());
		}
		stack.set(ModDataComponents.LOCKED, isLocked());
		stack.set(ModDataComponents.LOCK_VISIBLE, shouldShowLock());
		stack.set(ModDataComponents.TIER_VISIBLE, shouldShowTier());
		stack.set(ModDataComponents.UPGRADES_VISIBLE, shouldShowUpgrades());
		return stack;
	}
	public void restoreStack(ItemStack stack) {
		TankBinding binding = installRestoredStack(stack);
		publishRestoredStack(stack, binding);
	}

	@Nullable
	private TankBinding installRestoredStack(ItemStack stack) {
		installSavedLock(stack.getOrDefault(ModDataComponents.LOCKED, false));
		LinkedStorageEndpointData endpoint = stack.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		if (endpoint != null && level instanceof ServerLevel serverLevel) {
			TankBinding binding = installTankBinding(serverLevel, endpoint);
			if (binding != null) {
				return binding;
			}
		}
		installLinkedStorageBinding(null, null, null);
		installRestoredPartition(stack);
		if (endpoint == null && isPrimary() && isLocked() && level instanceof ServerLevel) {
			getLocalWrapper().seedMissingFluidMemory();
		}
		return null;
	}

	private void installRestoredPartition(ItemStack stack) {
		getLocalWrapper().loadPartition(TankItemContents.read(stack));
		if (stack.has(ModCoreDataComponents.STORAGE_UUID)) {
			getLocalWrapper().contentsUuid = stack.get(ModCoreDataComponents.STORAGE_UUID);
		}
	}

	private void publishRestoredStack(ItemStack stack, @Nullable TankBinding binding) {
		if (binding != null && level instanceof ServerLevel serverLevel) {
			publishTankBinding(serverLevel, binding);
			reregisterWithController();
		} else {
			getLocalWrapper().publishLinkedStorage();
			getLocalWrapper().publishPartition();
		}
		if (stack.has(DataComponents.CUSTOM_NAME)) {
			setCustomName(stack.get(DataComponents.CUSTOM_NAME));
		}
		if (stack.has(ModDataComponents.LOCK_VISIBLE) && stack.get(ModDataComponents.LOCK_VISIBLE) != shouldShowLock()) {
			toggleLockVisibility();
		}
		if (stack.has(ModDataComponents.TIER_VISIBLE) && stack.get(ModDataComponents.TIER_VISIBLE) != shouldShowTier()) {
			toggleTierVisiblity();
		}
		if (stack.has(ModDataComponents.UPGRADES_VISIBLE) && stack.get(ModDataComponents.UPGRADES_VISIBLE) != shouldShowUpgrades()) {
			toggleUpgradesVisiblity();
		}
		if (binding != null) {
			updateLinkedCarrier();
		}
	}

	public void restorePlacedStack(ItemStack stack) {
		restoreStackIntoGroup(stack);
	}

	private void restoreStackIntoGroup(ItemStack stack) {
		int restoredHeight = stack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1);
		TankTier.validateHeight(restoredHeight);
		primaryOffset = null;
		height = restoredHeight;
		TankBinding binding = installRestoredStack(stack);
		configureGroup(restoredHeight);
		publishRestoredStack(stack, binding);
	}

	public void restoreMovingStack(ItemStack stack) {
		packed = stack.getOrDefault(ModDataComponents.PACKED, false);
		restoreStackIntoGroup(stack);
		updateGroupModelStates();
	}

	public int getRenderCapacity() {
		return movingRenderCapacity >= 0 ? movingRenderCapacity : getStorageWrapper().getCapacity();
	}

	public void restoreMovingRenderStack(ItemStack stack, @Nullable BlockPos primary) {
		if (stack.isEmpty() || !(stack.getItem() instanceof TankBlockItem)) {
			return;
		}
		installLinkedStorageBinding(null, null, null);
		ItemStack renderStack = stack.copy();
		renderStack.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		renderStack.remove(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT);
		movingRenderCapacity = renderStack.getOrDefault(ModDataComponents.TANK_RENDER_CAPACITY, -1);
		primaryOffset = normalizePrimaryOffset(primary == null ? null : primary.subtract(worldPosition));
		height = isPrimary() ? renderStack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1) : 1;
		packed = renderStack.getOrDefault(ModDataComponents.PACKED, false);
		installSavedLock(renderStack.getOrDefault(ModDataComponents.LOCKED, false));
		installRestoredPartition(renderStack);
		publishRestoredStack(renderStack, null);
	}
	public static void tick(Level level, BlockPos pos, TankBlockEntity tank) {
		if (tank.isPrimary() && !tank.packed && !tank.isSecondaryLinkedStorageEndpoint(level)) {
			tank.getStorageWrapper().tickContainers(level.getGameTime());
			for (ITickableUpgrade upgrade : tank.getStorageWrapper().getUpgradeHandler().getWrappersThatImplement(ITickableUpgrade.class)) {
				upgrade.tick(null, level, pos);
			}
		}
		tank.updateFluidLighting();
	}
	@Override
	public boolean shouldDropContents() {
		return false;
	}
	@Override
	protected String getStorageType() {
		return TankStorageWrapper.STORAGE_TYPE;
	}
	@Override
	public SophisticatedOpenersCounter getOpenersCounter() {
		return openers;
	}
	@Override
	public void saveAdditional(ValueOutput out) {
		super.saveAdditional(out);
		writeStructure(out);
	}
	private void writeStructure(ValueOutput out) {
		out.discard(PRIMARY_OFFSET_TAG);
		out.discard(PRIMARY_POS_TAG);
		if (primaryOffset != null) {
			out.putLong(PRIMARY_OFFSET_TAG, primaryOffset.asLong());
		}
		out.putInt(HEIGHT_TAG, height);
		out.putBoolean(PACKED_TAG, packed);
	}
	@Override
	public void loadAdditional(ValueInput in) {
		readStructure(in);
		super.loadAdditional(in);
	}

	@Override
	void loadStorageData(ValueInput in) {
		if (!(level instanceof ServerLevel serverLevel)) {
			super.loadStorageData(in);
			if (getLinkedStorageEndpointData() == null) {
				in.read(CONTENTS_TAG, ContainerContents.CODEC).ifPresent(getLocalWrapper()::replaceContents);
			}
			return;
		}
		installSavedLock(in.getBooleanOr("locked", false));
		LinkedStorageEndpointData endpoint = readSavedEndpoint(in).orElse(null);
		TankBinding binding = endpoint == null ? null : installTankBinding(serverLevel, endpoint);
		TankStorageWrapper wrapper = getLocalWrapper();
		Optional<ValueInput> wrapperData = in.child(STORAGE_WRAPPER);
		if (binding != null) {
			wrapperData.ifPresent(wrapper::loadEndpointClientData);
			finishTankDataLoad(in);
			publishTankBinding(serverLevel, binding);
			return;
		}

		boolean replacingLink = getLinkedStorageEndpointData() != null || endpoint != null;
		installLinkedStorageBinding(null, null, null);
		if (replacingLink) {
			wrapper.installEmptyPartition();
		}
		Optional<ContainerContents> canonical = endpoint == null ? in.read(CONTENTS_TAG, ContainerContents.CODEC) : Optional.empty();
		boolean localWrapperData = endpoint == null && wrapperData.isPresent();
		if (localWrapperData) {
			wrapperData.ifPresent(wrapper::installTankWrapperData);
		}
		canonical.ifPresent(wrapper::installContents);
		boolean promoted = localWrapperData && canonical.isEmpty() && wrapper.promoteSlotNumbersToDefaults();
		boolean seeded = endpoint == null && isPrimary() && isLocked() && wrapper.seedMissingFluidMemory();
		if (localWrapperData || canonical.isPresent() || replacingLink) {
			wrapper.onContentsUpdated();
		}
		if (replacingLink) {
			wrapper.publishLinkedStorage();
		}
		wrapperData.ifPresent(wrapper::loadEndpointClientData);
		if (localWrapperData) {
			wrapper.finishWrapperLoad();
		}
		finishTankDataLoad(in);
		if (promoted || seeded || replacingLink) {
			setChanged();
		}
		if (seeded) {
			synchronize();
		}
	}

	private void finishTankDataLoad(ValueInput in) {
		loadSavedControllerLink(in);
		loadSynchronizedDataAfterLock(in);
	}

	private void readStructure(ValueInput in) {
		if (in.getLong(PRIMARY_OFFSET_TAG).isPresent()) {
			primaryOffset = normalizePrimaryOffset(BlockPos.of(in.getLongOr(PRIMARY_OFFSET_TAG, 0)));
		} else if (in.getLong(PRIMARY_POS_TAG).isPresent()) {
			primaryOffset = normalizePrimaryOffset(BlockPos.of(in.getLongOr(PRIMARY_POS_TAG, 0)).subtract(worldPosition));
		} else {
			primaryOffset = null;
		}
		height = in.getIntOr(HEIGHT_TAG, 1);
		TankTier.validateHeight(height);
		packed = in.getBooleanOr(PACKED_TAG, false);
	}
	@Nullable
	private static BlockPos normalizePrimaryOffset(@Nullable BlockPos primaryOffset) {
		return BlockPos.ZERO.equals(primaryOffset) ? null : primaryOffset;
	}
	@Override
	protected void saveSynchronizedData(ValueOutput out) {
		super.saveSynchronizedData(out);
		writeStructure(out);
	}
	@Override
	public void loadSynchronizedData(ValueInput in) {
		readStructure(in);
		super.loadSynchronizedData(in);
		updateFluidLighting();
	}
	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = super.getUpdateTag(registries);
		if (!isPrimary()) {
			return tag;
		}
		LinkedStorageEndpointData endpoint = getLinkedStorageEndpointData();
		if (endpoint != null && level instanceof ServerLevel server) {
			LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(server).manager();
			manager.resolveVirtualHost(endpoint.groupId()).filter(TankLinkedStorageHostWrapper.class::isInstance).map(TankLinkedStorageHostWrapper.class::cast)
					.ifPresent(host -> {
						tag.merge(ValueIOHelper.collectOutputToTag(registries,
								out -> out.store(SHARED_CONTENTS_TAG, ContainerContents.CODEC, host.getContents().copy())));
						tag.put(CARRIER_TAG, host.getVirtualCarrierSnapshot().orElseThrow());
						tag.putLong(REVISION_TAG, manager.getRevision(endpoint.groupId()));
						tag.putBoolean(PRIMARY_ENDPOINT_TAG, manager.isPrimaryEndpoint(endpoint.groupId(), endpoint.endpointId()));
					});
		} else {
			tag.merge(ValueIOHelper.collectOutputToTag(registries,
					out -> out.store(CONTENTS_TAG, ContainerContents.CODEC, getLocalWrapper().getContents().copy())));
		}
		return tag;
	}
	@Override
	public void onDataPacket(Connection connection, ValueInput in) {
		super.onDataPacket(connection, in);
		readClientSnapshot(in);
	}
	@Override
	public void handleUpdateTag(ValueInput in) {
		super.handleUpdateTag(in);
		readClientSnapshot(in);
	}
	private void readClientSnapshot(ValueInput in) {
		if (level == null || !level.isClientSide() || !isPrimary()) {
			return;
		}
		in.read(CONTENTS_TAG, ContainerContents.CODEC).ifPresent(getLocalWrapper()::replaceContents);
		LinkedStorageEndpointData endpoint = getLinkedStorageEndpointData();
		if (endpoint == null) {
			return;
		}
		in.read(SHARED_CONTENTS_TAG, ContainerContents.CODEC).ifPresent(contents -> {
			CompoundTag carrier = in.read(CARRIER_TAG, CompoundTag.CODEC).orElseGet(CompoundTag::new);
			Component name = Component.literal(carrier.getStringOr(TankLinkedStorageHostWrapper.DISPLAY_NAME_TAG, ""));
			int upgradeSlots = contents.upgrades().stacks().size();
			ClientLinkedStorageContents.updateContents(endpoint.groupId(), in.getLongOr(REVISION_TAG, 0), contents, name, 0, upgradeSlots, 0);
			CompoundTag descriptor = new CompoundTag();
			descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
			descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
			ClientLinkedStorageContents.updateHostDescriptor(endpoint.groupId(), descriptor);
			ClientLinkedStorageContents.getContents(endpoint.groupId())
					.ifPresent(shared -> bindClientLinkedStorage(endpoint,
							in.getBooleanOr(PRIMARY_ENDPOINT_TAG, false) ? LinkedStorageEndpointRole.PRIMARY : LinkedStorageEndpointRole.SECONDARY,
							TankLinkedStorageHostWrapper.FACTORY_ID, carrier));
		});
		updateFluidLighting();
	}
}
