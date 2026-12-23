package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.api.StorageContentsType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.stack.StackUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankContainerHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeItem;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public abstract class TankStorageWrapper extends StorageWrapper {
	static final String STORAGE_TYPE = "tank";
	static final String FLUID_TAG = "tankFluid";
	static final String CONTAINERS_TAG = "fluidContainers";
	private final Supplier<TankTier> tier;
	private final IntSupplier height;
	private final Supplier<HolderLookup.Provider> registries;
	private final BooleanSupplier locked;
	private final Runnable synchronize;
	@Nullable
	private TankFluidHandler tankFluidHandler;
	@Nullable
	private ItemStackHandler containerInventory;
	@Nullable
	private TankContainerHandler containerHandler;
	@Nullable
	private TankContainerHandler lockedContainerHandler;
	private long containerCooldown;
	private long executedContainerTransfers;

	protected TankStorageWrapper(Runnable persist, Runnable synchronize, Supplier<TankTier> tier, IntSupplier height,
			Supplier<HolderLookup.Provider> registries, BooleanSupplier locked) {
		super(() -> persist, synchronize, persist);
		this.tier = tier;
		this.height = height;
		this.registries = registries;
		this.locked = locked;
		this.synchronize = synchronize;
		settingsHandler.addFluidMemoryCategory(registries);
	}

	public int getCapacity() {
		return getLinkedStorage().map(storage -> ((TankStorageWrapper) storage).getCapacity())
				.orElseGet(() -> tier.get().capacity(height.getAsInt(), getStackMultiplier()));
	}

	public double getStackMultiplier() {
		double multiplier = getBaseStackSizeMultiplier();
		for (StackUpgradeItem.Wrapper wrapper : getUpgradeHandler().getTypeWrappers(StackUpgradeItem.TYPE)) {
			multiplier *= wrapper.getStackSizeMultiplier();
		}
		return multiplier;
	}

	public TankFluidHandler getTankFluidHandler() {
		if (isLinkedStorage()) {
			return ((TankStorageWrapper) getLinkedStorage().orElseThrow()).getTankFluidHandler();
		}
		if (tankFluidHandler == null) {
			TankFluidHandler handler = new TankFluidHandler(this::getCapacity, this::getMaxTransfer, this::getWrappedStorageStack, locked,
					settingsHandler.getTypeCategory(FluidMemorySettingsCategory.class), this::shouldVoidFluid, this::persistFluid, synchronize);
			handler.load(registries.get(), getContentsNbt().getCompound(FLUID_TAG));
			tankFluidHandler = handler;
		}
		return tankFluidHandler;
	}

	public IStorageFluidHandler getFluidAccess(BooleanSupplier endpointLocked, boolean playerInsertion) {
		return TankFluidHandler.access(this::getTankFluidHandler, endpointLocked, playerInsertion);
	}

	public void updateFluidLock(boolean locked) {
		getTankFluidHandler().updateLockMemory(locked);
	}

	public boolean seedMissingFluidMemory() {
		FluidMemorySettingsCategory memory = settingsHandler.getTypeCategory(FluidMemorySettingsCategory.class);
		return !memory.isInitialized() && memory
				.setRemembered(FluidStack.parseOptional(registries.get(), getContentsNbt().getCompound(FLUID_TAG).getCompound(TankFluidHandler.FLUID_TAG)));
	}

	private int getMaxTransfer() {
		double adjustedMultiplier = 1 + Config.SERVER.pumpUpgrade.stackMultiplierRatio.get() * (getStackMultiplier() - 1);
		return (int) Math.min(Integer.MAX_VALUE,
				Math.max(FluidType.BUCKET_VOLUME, Config.SERVER.pumpUpgrade.maxInputOutput.get() * (double) getFluidTransferScale() * adjustedMultiplier));
	}

	public ItemStackHandler getContainerInventory() {
		if (isLinkedStorage()) {
			return ((TankStorageWrapper) getLinkedStorage().orElseThrow()).getContainerInventory();
		}
		if (containerInventory == null) {
			ItemStackHandler inventory = new ItemStackHandler(4) {
				@Override
				protected void onContentsChanged(int slot) {
					getContentsNbt().put(CONTAINERS_TAG, serializeNBT(registries.get()));
					save();
				}
				@Override
				public boolean isItemValid(int slot, ItemStack stack) {
					return getContainerHandler().isItemValid(slot, stack);
				}
			};
			inventory.deserializeNBT(registries.get(), getContentsNbt().getCompound(CONTAINERS_TAG));
			containerInventory = inventory;
		}
		return containerInventory;
	}

	public TankContainerHandler getContainerHandler() {
		return getContainerHandler(locked.getAsBoolean());
	}

	private TankContainerHandler getContainerHandler(boolean endpointLocked) {
		if (endpointLocked) {
			if (lockedContainerHandler == null) {
				lockedContainerHandler = createContainerHandler(true, false);
			}
			return lockedContainerHandler;
		}
		if (containerHandler == null) {
			containerHandler = createContainerHandler(false, false);
		}
		return containerHandler;
	}

	private TankContainerHandler createContainerHandler(boolean endpointLocked, boolean playerInsertion) {
		return new TankContainerHandler(getContainerInventory()) {
			@Override
			public FluidStack getContents() {
				return getTankFluidHandler().getFluidInTank(0);
			}
			@Override
			public int getTankCapacity() {
				return getCapacity();
			}
			@Override
			public int fill(FluidStack resource, IFluidHandler.FluidAction action, boolean ignoreInOutLimit) {
				int accepted = getTankFluidHandler().fill(resource, action, ignoreInOutLimit, endpointLocked, playerInsertion);
				if (action.execute() && accepted > 0) {
					executedContainerTransfers++;
				}
				return accepted;
			}
			@Override
			public FluidStack drain(int maxDrain, IFluidHandler.FluidAction action, boolean ignoreInOutLimit) {
				FluidStack drained = getTankFluidHandler().drain(maxDrain, action, ignoreInOutLimit);
				if (action.execute() && !drained.isEmpty()) {
					executedContainerTransfers++;
				}
				return drained;
			}
		};
	}

	public void interactWithContainer(ItemStack stack, Consumer<ItemStack> updateStack, boolean endpointLocked) {
		createContainerHandler(endpointLocked, true).interactWithCursorStack(stack, updateStack);
	}

	public void tickContainers(long gameTime) {
		tickContainers(gameTime, locked.getAsBoolean());
	}

	public void tickContainers(long gameTime, boolean endpointLocked) {
		if (isLinkedStorage()) {
			((TankStorageWrapper) getLinkedStorage().orElseThrow()).tickContainers(gameTime, endpointLocked);
			return;
		}
		if (gameTime >= containerCooldown) {
			long before = executedContainerTransfers;
			getContainerHandler(endpointLocked).processContainers();
			if (executedContainerTransfers != before) {
				containerCooldown = gameTime + 20;
			}
		}
	}

	public boolean hasContainerItems() {
		for (int slot = 0; slot < getContainerInventory().getSlots(); slot++) {
			if (!getContainerInventory().getStackInSlot(slot).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	public List<ItemStack> removeContainerItems() {
		List<ItemStack> removed = new ArrayList<>();
		for (int slot = 0; slot < getContainerInventory().getSlots(); slot++) {
			removed.add(getContainerInventory().getStackInSlot(slot).copy());
			getContainerInventory().setStackInSlot(slot, ItemStack.EMPTY);
		}
		return removed;
	}

	private void persistFluid() {
		getContentsNbt().put(FLUID_TAG, getTankFluidHandler().save(registries.get()));
		save();
	}

	CompoundTag partitionContents(FluidStack fluid, List<ItemStack> upgrades, boolean retainSettings) {
		CompoundTag data = retainSettings ? saveCanonicalData(new CompoundTag()) : new CompoundTag();
		CompoundTag contents = new CompoundTag();
		if (retainSettings && getContentsNbt().contains(CONTAINERS_TAG)) {
			contents.put(CONTAINERS_TAG, getContentsNbt().getCompound(CONTAINERS_TAG).copy());
		}
		CompoundTag fluidData = new CompoundTag();
		if (!fluid.isEmpty()) {
			fluidData.put(TankFluidHandler.FLUID_TAG, fluid.save(registries.get()));
		}
		contents.put(FLUID_TAG, fluidData);
		ItemStackHandler upgradeInventory = new ItemStackHandler(tier.get().upgradeSlots());
		for (int slot = 0; slot < upgrades.size(); slot++) {
			upgradeInventory.setStackInSlot(slot, upgrades.get(slot).copy());
		}
		contents.put(UpgradeHandler.UPGRADE_INVENTORY_TAG, upgradeInventory.serializeNBT(registries.get()));
		data.put(CONTENTS_TAG, contents);
		data.putInt(NUMBER_OF_UPGRADE_SLOTS_TAG, tier.get().upgradeSlots());
		return data;
	}

	void applyPartition(CompoundTag data) {
		loadCanonicalData(data);
		publishPartition();
	}

	void publishPartition() {
		getUpgradeHandler().setRenderUpgradeItems();
		save();
		onUpgradeRefresh();
		synchronize.run();
	}

	private boolean shouldVoidFluid(FluidStack fluid, VoidType type) {
		return getUpgradeHandler().getTypeWrappers(VoidUpgradeItem.TYPE).stream().anyMatch(wrapper -> wrapper.shouldVoidFluid(fluid, type));
	}

	@Override
	public Optional<IStorageFluidHandler> getFluidHandler() {
		return Optional.of(isLinkedStorage() ? getFluidAccess(locked, false) : getTankFluidHandler());
	}

	@Override
	public double getMinimumStackMultiplierRequired() {
		return (double) getTankFluidHandler().getFluidInTank(0).getAmount() / tier.get().capacity(height.getAsInt(), 1);
	}

	@Override
	public int getFluidTransferScale() {
		return height.getAsInt();
	}

	@Override
	public Set<StorageContentsType> getSupportedContents() {
		return Set.of(StorageContentsType.FLUID);
	}

	@Override
	public Optional<UUID> getContentsUuid() {
		if (isLinkedStorage()) {
			return getLinkedStorage().orElseThrow().getContentsUuid();
		}
		if (contentsUuid == null) {
			contentsUuid = UUID.randomUUID();
			save();
		}
		return Optional.of(contentsUuid);
	}

	@Override
	public int getDefaultNumberOfInventorySlots() {
		return 0;
	}

	@Override
	public int getNumberOfInventorySlots() {
		return 0;
	}

	@Override
	public int getDefaultNumberOfUpgradeSlots() {
		return tier.get().upgradeSlots();
	}

	@Override
	protected boolean isAllowedInStorage(ItemStack stack) {
		return false;
	}

	@Override
	protected UpgradeHandler createUpgradeHandler(int slots, CompoundTag contents, Runnable saveHandler, Runnable invalidateCaches) {
		return new TankUpgradeHandler(slots, this, contents, saveHandler, invalidateCaches) {
			@Override
			public void refreshUpgradeWrappers() {
				super.refreshUpgradeWrappers();
				onUpgradeRefresh();
			}
		};
	}

	@Override
	public void onContentsNbtUpdated() {
		tankFluidHandler = null;
		containerInventory = null;
		containerHandler = null;
		lockedContainerHandler = null;
		super.onContentsNbtUpdated();
	}

	@Override
	void loadCanonicalData(CompoundTag tag) {
		tankFluidHandler = null;
		containerInventory = null;
		containerHandler = null;
		lockedContainerHandler = null;
		if (!tag.contains(CONTENTS_TAG)) {
			tag.put(CONTENTS_TAG, new CompoundTag());
		}
		if (!tag.contains(NUMBER_OF_UPGRADE_SLOTS_TAG)) {
			tag.putInt(NUMBER_OF_UPGRADE_SLOTS_TAG, tier.get().upgradeSlots());
		}
		super.loadCanonicalData(tag);
	}

	@Override
	void clearCanonicalStorageData() {
		tankFluidHandler = null;
		containerInventory = null;
		containerHandler = null;
		lockedContainerHandler = null;
		super.clearCanonicalStorageData();
	}
}
