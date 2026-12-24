package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fml.util.thread.SidedThreadGroups;
import net.minecraftforge.registries.ForgeRegistries;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.api.StorageContentsType;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SortBy;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryIOHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.ItemStackKey;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointProvider;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderInfo;
import net.p3pp3rf1y.sophisticatedcore.settings.SettingsHandler;
import net.p3pp3rf1y.sophisticatedcore.settings.itemdisplay.ItemDisplaySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.settings.nosort.NoSortSettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.stack.StackUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.util.InventorySorter;
import net.p3pp3rf1y.sophisticatedcore.util.NBTHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.settings.StorageSettingsHandler;

import javax.annotation.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

public abstract class StorageWrapper implements IStorageWrapper, ILinkedStorageEndpointProvider {
	public static final String MAIN_COLOR_TAG = "mainColor";
	public static final String ACCENT_COLOR_TAG = "accentColor";
	public static final String UUID_TAG = "uuid";
	public static final String OPEN_TAB_ID_TAG = "openTabId";
	public static final String CONTENTS_TAG = "contents";
	public static final String NUMBER_OF_INVENTORY_SLOTS_TAG = "numberOfInventorySlots";
	public static final String NUMBER_OF_UPGRADE_SLOTS_TAG = "numberOfUpgradeSlots";
	public static final String RENDER_INFO_TAG = "renderInfo";
	public static final String SORT_BY_TAG = "sortBy";
	private final Supplier<Runnable> getSaveHandler;

	@Nullable
	private InventoryHandler inventoryHandler = null;
	@Nullable
	private InventoryIOHandler inventoryIOHandler = null;
	@Nullable
	private UpgradeHandler upgradeHandler = null;
	private CompoundTag contentsNbt = new CompoundTag();
	private CompoundTag settingsNbt = new CompoundTag();
	protected final StorageSettingsHandler settingsHandler;
	private final StorageRenderInfo renderInfo;
	private CompoundTag renderInfoNbt = new CompoundTag();
	private boolean renderInfoValidationPending = true;

	@Nullable
	protected UUID contentsUuid = null;

	private int openTabId = -1;
	protected int numberOfInventorySlots = 0;

	protected int numberOfUpgradeSlots = -1;
	private SortBy sortBy = SortBy.NAME;
	private int columnsTaken = 0;
	private int mainColor = -1;
	private int accentColor = -1;

	private Runnable upgradeCachesInvalidatedHandler = () -> {
	};

	private final Map<Class<? extends IUpgradeWrapper>, Consumer<? extends IUpgradeWrapper>> upgradeDefaultsHandlers = new HashMap<>();
	private Runnable onInventoryForInputOutputHandlerRefresh = () -> {
	};
	@Nullable
	private IStorageWrapper linkedStorage = null;
	@Nullable
	private Object linkedInventory;
	@Nullable
	private Object linkedUpgrades;
	@Nullable
	private IStorageFluidHandler linkedFluidHandler;
	@Nullable
	private IEnergyStorage linkedEnergyStorage;
	@Nullable
	private LinkedStorageEndpointData linkedStorageEndpoint;
	@Nullable
	private LinkedStorageEndpointRole linkedStorageEndpointRole;

	protected StorageWrapper(Supplier<Runnable> getSaveHandler, Runnable onSerializeRenderInfo, Runnable markContentsDirty) {
		this(getSaveHandler, onSerializeRenderInfo, markContentsDirty, 1, false);
	}

	protected StorageWrapper(Supplier<Runnable> getSaveHandler, Runnable onSerializeRenderInfo, Runnable markContentsDirty, int numberOfDisplayItems,
			boolean showsCountsAndFillRatios) {
		this.getSaveHandler = getSaveHandler;
		renderInfo = new StorageRenderInfo(getSaveHandler, showsCountsAndFillRatios, onSerializeRenderInfo);
		settingsHandler = new StorageSettingsHandler(settingsNbt, markContentsDirty, this::getInventoryHandler, () -> renderInfo) {

			@Override
			protected int getNumberOfDisplayItems() {
				return numberOfDisplayItems;
			}

			@Override
			protected boolean canDeselectDisplayItems() {
				return StorageWrapper.this.canDeselectDisplayItems();
			}
		};
	}

	private final class StorageRenderInfo extends RenderInfo {
		private final Runnable onSerializeRenderInfo;

		private StorageRenderInfo(Supplier<Runnable> getSaveHandler, boolean showsCountsAndFillRatios, Runnable onSerializeRenderInfo) {
			super(getSaveHandler, showsCountsAndFillRatios);
			this.onSerializeRenderInfo = onSerializeRenderInfo;
		}

		@Override
		protected void serializeRenderInfo(CompoundTag renderInfo) {
			renderInfoNbt = renderInfo;
			onRenderInfoSerialized(renderInfo);
			onSerializeRenderInfo.run();
		}

		@Override
		protected Optional<CompoundTag> getRenderInfoTag() {
			return Optional.of(renderInfoNbt);
		}

		private void loadInitialProjection(CompoundTag projection) {
			renderInfoNbt = projection.copy();
			deserialize();
		}
	}

	protected void loadInitialRenderProjection(CompoundTag projection) {
		renderInfo.loadInitialProjection(projection);
	}

	protected boolean canDeselectDisplayItems() {
		return true;
	}

	@Override
	public Set<StorageContentsType> getSupportedContents() {
		return Set.of(StorageContentsType.ITEM);
	}

	protected void onRenderInfoSerialized(CompoundTag renderInfo) {
		// Hook for linked virtual hosts to include their render projection in the carrier snapshot.
	}

	public void setContentsUuid(@Nullable UUID contentsUuid) {
		this.contentsUuid = contentsUuid;
	}

	@Override
	public SettingsHandler getSettingsHandler() {
		if (linkedStorage != null) {
			return linkedStorage.getSettingsHandler();
		}
		return settingsHandler;
	}

	@Override
	public UpgradeHandler getUpgradeHandler() {
		if (linkedStorage != null) {
			return linkedStorage.getUpgradeHandler();
		}
		UpgradeHandler handler = upgradeHandler;
		if (handler == null) {
			handler = createUpgradeHandler(getNumberOfUpgradeSlots(), getContentsNbt(), getSaveHandler.get(), () -> {
				if (inventoryHandler != null) {
					inventoryHandler.clearListeners();
					inventoryHandler.setBaseSlotLimit(StackUpgradeItem.getInventorySlotLimit(this));
				}
				getInventoryHandler().addListener(getSettingsHandler().getTypeCategory(ItemDisplaySettingsCategory.class)::itemChanged);
				refreshInventoryForInputOutput();
				getSettingsHandler().getTypeCategory(ItemDisplaySettingsCategory.class).itemsChanged(); // in case stack upgrade changed need to send updated
																										// fill ratios to client
			});
			upgradeHandler = handler;
			upgradeDefaultsHandlers.forEach(this::registerUpgradeDefaultsHandlerInUpgradeHandler);
		}
		return handler;
	}

	protected UpgradeHandler createUpgradeHandler(int slots, CompoundTag contents, Runnable saveHandler, Runnable invalidateCaches) {
		return new UpgradeHandler(slots, this, contents, saveHandler, invalidateCaches) {
			@Override
			public boolean isItemValid(int slot, ItemStack stack) {
				return super.isItemValid(slot, stack)
						&& (stack.isEmpty() || SophisticatedStorage.MOD_ID.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()).getNamespace())
								|| stack.is(ModItems.STORAGE_UPGRADE_TAG));
			}

			@Override
			public void refreshUpgradeWrappers() {
				super.refreshUpgradeWrappers();
				onUpgradeRefresh();
			}
		};
	}

	private <T extends IUpgradeWrapper> void registerUpgradeDefaultsHandlerInUpgradeHandler(Class<T> wrapperClass,
			Consumer<? extends IUpgradeWrapper> defaultsHandler) {
		// noinspection DataFlowIssue, unchecked - only called after upgradeHandler is initialized
		upgradeHandler.registerUpgradeDefaultsHandler(wrapperClass, (Consumer<T>) defaultsHandler);
	}

	@Override
	public void setUpgradeCachesInvalidatedHandler(Runnable handler) {
		upgradeCachesInvalidatedHandler = handler;
	}

	protected abstract void onUpgradeRefresh();

	public CompoundTag save(CompoundTag tag) {
		if (linkedStorage != null) {
			return saveEndpointData(tag);
		}
		saveContents(tag);
		saveData(tag);
		return tag;
	}

	private void saveContents(CompoundTag tag) {
		tag.put(CONTENTS_TAG, getContentsNbt().copy());
	}

	CompoundTag saveData(CompoundTag tag) {
		if (linkedStorage != null) {
			return saveEndpointData(tag);
		}
		if (!settingsNbt.isEmpty()) {
			tag.put("settings", settingsNbt);
		}
		if (!renderInfoNbt.isEmpty()) {
			tag.put("renderInfo", renderInfoNbt);
		}
		if (contentsUuid != null) {
			tag.put(UUID_TAG, NbtUtils.createUUID(contentsUuid));
		}
		if (openTabId >= 0) {
			tag.putInt(OPEN_TAB_ID_TAG, openTabId);
		}
		tag.putString(SORT_BY_TAG, sortBy.getSerializedName());
		if (columnsTaken > 0) {
			tag.putInt("columnsTaken", columnsTaken);
		}
		if (numberOfInventorySlots > 0) {
			tag.putInt("numberOfInventorySlots", numberOfInventorySlots);
		}
		if (numberOfUpgradeSlots > -1) {
			tag.putInt("numberOfUpgradeSlots", numberOfUpgradeSlots);
		}
		if (mainColor > -1) {
			tag.putInt(MAIN_COLOR_TAG, mainColor);
		}
		if (accentColor > -1) {
			tag.putInt(ACCENT_COLOR_TAG, accentColor);
		}
		return tag;
	}

	CompoundTag saveEndpointData(CompoundTag tag) {
		if (!renderInfoNbt.isEmpty()) {
			tag.put(RENDER_INFO_TAG, renderInfoNbt.copy());
		}
		if (openTabId >= 0) {
			tag.putInt(OPEN_TAB_ID_TAG, openTabId);
		}
		if (mainColor != -1) {
			tag.putInt(MAIN_COLOR_TAG, mainColor);
		}
		if (accentColor != -1) {
			tag.putInt(ACCENT_COLOR_TAG, accentColor);
		}
		return tag;
	}

	CompoundTag saveCanonicalData(CompoundTag tag) {
		tag.put(CONTENTS_TAG, getContentsNbt().copy());
		if (!settingsNbt.isEmpty()) {
			tag.put(SETTINGS_TAG, settingsNbt.copy());
		}
		writeCanonicalMetadata(tag);
		return tag;
	}

	protected void attachCanonicalData(CompoundTag tag) {
		tag.put(CONTENTS_TAG, getContentsNbt());
		tag.put(SETTINGS_TAG, settingsNbt);
		writeCanonicalMetadata(tag);
	}

	private void writeCanonicalMetadata(CompoundTag tag) {
		tag.putInt(NUMBER_OF_INVENTORY_SLOTS_TAG, getNumberOfInventorySlots());
		tag.putInt(NUMBER_OF_UPGRADE_SLOTS_TAG, getNumberOfUpgradeSlots());
		tag.putString(SORT_BY_TAG, sortBy.getSerializedName());
	}

	public void load(CompoundTag tag) {
		loadContents(tag);
		loadData(tag);
		finishWrapperLoad();
	}

	void finishWrapperLoad() {
		if (inventoryHandler != null) {
			initInventoryHandler();
		}
		if (upgradeHandler != null) {
			getUpgradeHandler().refreshUpgradeWrappers();
		}
		if (Thread.currentThread().getThreadGroup() == SidedThreadGroups.SERVER && getRenderInfo().getUpgradeItems().size() != getUpgradeHandler().getSlots()) {
			getUpgradeHandler().setRenderUpgradeItems();
		}
	}

	void installTankWrapperData(CompoundTag tag) {
		contentsNbt = tag.getCompound(CONTENTS_TAG);
		settingsNbt = tag.getCompound(SETTINGS_TAG);
		settingsHandler.reloadFrom(settingsNbt);
		contentsUuid = NBTHelper.getTagValue(tag, UUID_TAG, CompoundTag::get).map(NbtUtils::loadUUID).orElse(null);
		sortBy = NBTHelper.getString(tag, SORT_BY_TAG).map(SortBy::fromName).orElse(SortBy.NAME);
		columnsTaken = NBTHelper.getInt(tag, "columnsTaken").orElse(0);
		readSlotNumbers(tag);
	}

	void loadEndpointData(CompoundTag tag) {
		renderInfoNbt = tag.getCompound(RENDER_INFO_TAG);
		renderInfo.deserializeFrom(renderInfoNbt);
		renderInfoValidationPending = true;
		openTabId = NBTHelper.getInt(tag, OPEN_TAB_ID_TAG).orElse(-1);
		mainColor = NBTHelper.getInt(tag, MAIN_COLOR_TAG).orElse(-1);
		accentColor = NBTHelper.getInt(tag, ACCENT_COLOR_TAG).orElse(-1);
	}

	void loadCanonicalData(CompoundTag tag) {
		contentsNbt = tag.contains(CONTENTS_TAG) ? tag.getCompound(CONTENTS_TAG) : new CompoundTag();
		settingsNbt = tag.getCompound(SETTINGS_TAG);
		if (!tag.contains(SETTINGS_TAG)) {
			tag.put(SETTINGS_TAG, settingsNbt);
		}
		settingsHandler.reloadFrom(settingsNbt);
		numberOfInventorySlots = tag.getInt(NUMBER_OF_INVENTORY_SLOTS_TAG);
		numberOfUpgradeSlots = tag.getInt(NUMBER_OF_UPGRADE_SLOTS_TAG);
		sortBy = NBTHelper.getString(tag, SORT_BY_TAG).map(SortBy::fromName).orElse(SortBy.NAME);
		inventoryHandler = null;
		upgradeHandler = null;
		inventoryIOHandler = null;
	}

	private void loadData(CompoundTag tag) {
		settingsNbt = tag.getCompound("settings");
		settingsHandler.reloadFrom(settingsNbt);
		renderInfoNbt = tag.getCompound("renderInfo");
		renderInfo.deserializeFrom(renderInfoNbt);
		renderInfoValidationPending = true;
		contentsUuid = NBTHelper.getTagValue(tag, UUID_TAG, CompoundTag::get).map(NbtUtils::loadUUID).orElse(null);
		openTabId = NBTHelper.getInt(tag, OPEN_TAB_ID_TAG).orElse(-1);
		sortBy = NBTHelper.getString(tag, SORT_BY_TAG).map(SortBy::fromName).orElse(SortBy.NAME);
		columnsTaken = NBTHelper.getInt(tag, "columnsTaken").orElse(0);
		loadSlotNumbers(tag);
		mainColor = NBTHelper.getInt(tag, MAIN_COLOR_TAG).orElse(-1);
		accentColor = NBTHelper.getInt(tag, ACCENT_COLOR_TAG).orElse(-1);
	}

	protected void loadSlotNumbers(CompoundTag tag) {
		readSlotNumbers(tag);
		if (promoteSlotNumbersToDefaults()) {
			save();
		}
	}

	private void readSlotNumbers(CompoundTag tag) {
		numberOfInventorySlots = NBTHelper.getInt(tag, NUMBER_OF_INVENTORY_SLOTS_TAG).orElse(0);
		numberOfUpgradeSlots = NBTHelper.getInt(tag, NUMBER_OF_UPGRADE_SLOTS_TAG).orElse(-1);
	}

	protected boolean promoteSlotNumbersToDefaults() {
		boolean changed = false;
		int defaultNumberOfInventorySlots = getDefaultNumberOfInventorySlots();
		if (numberOfInventorySlots < defaultNumberOfInventorySlots) {
			numberOfInventorySlots = defaultNumberOfInventorySlots;
			changed = true;
		}

		int defaultNumberOfUpgradeSlots = getDefaultNumberOfUpgradeSlots();
		if (numberOfUpgradeSlots < defaultNumberOfUpgradeSlots) {
			numberOfUpgradeSlots = defaultNumberOfUpgradeSlots;
			changed = true;
		}
		return changed;
	}

	@Override
	public void onInit(Level level) {
		IStorageWrapper.super.onInit(level);
		if (renderInfoValidationPending && !level.isClientSide()) {
			getRenderInfo().validate(this, level);
			renderInfoValidationPending = false;
		}
	}

	private void loadContents(CompoundTag tag) {
		if (tag.contains(CONTENTS_TAG)) {
			contentsNbt = tag.getCompound(CONTENTS_TAG);
			onContentsNbtUpdated();
		}
	}

	@Override
	public void setContentsChangeHandler(Runnable saveHandler) {
		// noop
	}

	@Override
	public ITrackedContentsItemHandler getInventoryForUpgradeProcessing() {
		if (linkedStorage != null) {
			return linkedStorage.getInventoryForUpgradeProcessing();
		}
		return getInventoryHandler();
	}

	@Override
	public InventoryHandler getInventoryHandler() {
		if (linkedStorage != null) {
			return linkedStorage.getInventoryHandler();
		}
		InventoryHandler handler = inventoryHandler;
		if (handler == null) {
			handler = initInventoryHandler();
		}
		return handler;
	}

	private InventoryHandler initInventoryHandler() {
		InventoryHandler handler = new InventoryHandler(getNumberOfInventorySlots(), this, getContentsNbt(), getSaveHandler.get(),
				StackUpgradeItem.getInventorySlotLimit(this), Config.SERVER.stackUpgrade) {
			@Override
			protected boolean isAllowed(ItemStack stack) {
				return isAllowedInStorage(stack);
			}
		};
		inventoryHandler = handler;
		handler.addListener(getSettingsHandler().getTypeCategory(ItemDisplaySettingsCategory.class)::itemChanged);
		handler.setShouldInsertIntoEmpty(this::emptyInventorySlotsAcceptItems);
		return handler;
	}

	protected boolean emptyInventorySlotsAcceptItems() {
		return true;
	}

	protected CompoundTag getContentsNbt() {
		return contentsNbt;
	}

	public int getNumberOfInventorySlots() {
		if (linkedStorage != null) {
			return linkedStorage.getInventoryHandler().getSlots();
		}
		if (numberOfInventorySlots > 0) {
			return numberOfInventorySlots;
		}
		numberOfInventorySlots = getDefaultNumberOfInventorySlots();
		save();

		return numberOfInventorySlots;
	}

	protected void save() {
		getSaveHandler.get().run();
	}

	public abstract int getDefaultNumberOfInventorySlots();

	protected abstract boolean isAllowedInStorage(ItemStack stack);

	@Override
	public int getNumberOfSlotRows() {
		if (linkedStorage != null) {
			return linkedStorage.getNumberOfSlotRows();
		}
		int itemInventorySlots = getNumberOfInventorySlots();
		return (int) Math.ceil(itemInventorySlots <= 81 ? (double) itemInventorySlots / 9 : (double) itemInventorySlots / 12);
	}

	@Override
	public ITrackedContentsItemHandler getInventoryForInputOutput() {
		if (inventoryIOHandler == null) {
			inventoryIOHandler = new InventoryIOHandler(this);
		}
		return inventoryIOHandler.getFilteredItemHandler();
	}

	private int getNumberOfUpgradeSlots() {
		if (linkedStorage != null) {
			return linkedStorage.getUpgradeHandler().getSlots();
		}
		if (numberOfUpgradeSlots >= 0) {
			return numberOfUpgradeSlots;
		}
		numberOfUpgradeSlots = getDefaultNumberOfUpgradeSlots();
		save();

		return numberOfUpgradeSlots;
	}

	public abstract int getDefaultNumberOfUpgradeSlots();

	@Override
	public int getMainColor() {
		return mainColor;
	}

	public boolean hasMainColor() {
		return mainColor > -1;
	}

	@Override
	public int getAccentColor() {
		return accentColor;
	}

	public boolean hasAccentColor() {
		return accentColor > -1;
	}

	@Override
	public Optional<Integer> getOpenTabId() {
		return openTabId >= 0 ? Optional.of(openTabId) : Optional.empty();
	}

	@Override
	public void setOpenTabId(int openTabId) {
		this.openTabId = openTabId;
		save();
	}

	@Override
	public void removeOpenTabId() {
		openTabId = -1;
		save();
	}

	@Override
	public void setColors(int mainColor, int accentColor) {
		this.mainColor = mainColor;
		this.accentColor = accentColor;
		save();
	}

	@Override
	public void setSortBy(SortBy sortBy) {
		if (linkedStorage != null) {
			linkedStorage.setSortBy(sortBy);
			return;
		}
		this.sortBy = sortBy;
		saveSortBy();
	}

	protected void saveSortBy() {
		save();
	}

	@Override
	public SortBy getSortBy() {
		if (linkedStorage != null) {
			return linkedStorage.getSortBy();
		}
		return sortBy;
	}

	@Override
	public void sort() {
		if (linkedStorage != null) {
			linkedStorage.sort();
			return;
		}
		Set<Integer> slotIndexesExcludedFromSort = new HashSet<>();
		slotIndexesExcludedFromSort.addAll(getSettingsHandler().getTypeCategory(NoSortSettingsCategory.class).getNoSortSlots());
		slotIndexesExcludedFromSort.addAll(getInventoryHandler().getNoSortSlots());
		MemorySettingsCategory memorySettings = getSettingsHandler().getTypeCategory(MemorySettingsCategory.class);
		InventorySorter.sortHandler(getInventoryHandler(), getComparator(), slotIndexesExcludedFromSort, memorySettings.getSlotIndexes(),
				memorySettings::matchesFilter);
	}

	private Comparator<Map.Entry<ItemStackKey, Integer>> getComparator() {
		return switch (getSortBy()) {
			case COUNT -> InventorySorter.BY_COUNT;
			case TAGS -> InventorySorter.BY_TAGS;
			case NAME -> InventorySorter.BY_NAME;
			case MOD -> InventorySorter.BY_MOD;
		};
	}

	@Override
	public void onContentsNbtUpdated() {
		if (linkedStorage != null) {
			refreshInventoryForInputOutput();
			return;
		}
		inventoryHandler = null;
		upgradeHandler = null;
		refreshInventoryForUpgradeProcessing();
	}

	@Override
	public void refreshInventoryForUpgradeProcessing() {
		refreshInventoryForInputOutput();
	}

	@Override
	public void refreshInventoryForInputOutput() {
		inventoryIOHandler = null;
		if (linkedStorage == null || refreshLinkedHandlers()) {
			upgradeCachesInvalidatedHandler.run();
		}
		onInventoryForInputOutputHandlerRefresh.run();
	}

	@Override
	public void registerOnInventoryInputOutputHandlerRefreshListener(Runnable onInventoryForInputOutputHandlerRefresh) {
		this.onInventoryForInputOutputHandlerRefresh = onInventoryForInputOutputHandlerRefresh;
	}

	@Override
	public void setPersistent(boolean persistent) {
		// noop
	}

	@Override
	public void fillWithLoot(Player playerEntity) {
		// noop
	}

	@Override
	public RenderInfo getRenderInfo() {
		return renderInfo;
	}

	@Override
	public void setColumnsTaken(int columnsTaken, boolean hasChanged) {
		if (linkedStorage != null) {
			linkedStorage.setColumnsTaken(columnsTaken, hasChanged);
			return;
		}
		this.columnsTaken = columnsTaken;
		save();
	}

	@Override
	public int getColumnsTaken() {
		return linkedStorage != null ? linkedStorage.getColumnsTaken() : columnsTaken;
	}

	public void changeSize(int additionalInventorySlots, int additionalUpgradeSlots) {
		if (linkedStorage != null) {
			if (linkedStorage instanceof StorageWrapper storageWrapper) {
				storageWrapper.changeSize(additionalInventorySlots, additionalUpgradeSlots);
			}
			return;
		}
		numberOfInventorySlots += additionalInventorySlots;
		getInventoryHandler().changeSlots(additionalInventorySlots);

		numberOfUpgradeSlots += additionalUpgradeSlots;
		getUpgradeHandler().increaseSize(additionalUpgradeSlots);
	}

	public <T extends IUpgradeWrapper> void registerUpgradeDefaultsHandler(Class<T> upgradeClass, Consumer<T> defaultsHandler) {
		upgradeDefaultsHandlers.put(upgradeClass, defaultsHandler);
	}

	void setLinkedStorage(@Nullable IStorageWrapper linkedStorage) {
		if (installLinkedStorage(linkedStorage)) {
			publishLinkedStorage();
		}
	}

	boolean installLinkedStorage(@Nullable IStorageWrapper linkedStorage) {
		if (this.linkedStorage == linkedStorage) {
			return false;
		}
		this.linkedStorage = linkedStorage;
		return true;
	}

	boolean publishLinkedStorage() {
		boolean handlersChanged = refreshLinkedHandlers();
		inventoryIOHandler = null;
		if (handlersChanged) {
			upgradeCachesInvalidatedHandler.run();
		}
		onInventoryForInputOutputHandlerRefresh.run();
		return handlersChanged;
	}

	boolean refreshLinkedHandlers() {
		Object inventory = linkedStorage == null ? null : linkedStorage.getInventoryHandler();
		Object upgrades = linkedStorage == null ? null : linkedStorage.getUpgradeHandler();
		IStorageFluidHandler fluid = linkedStorage == null ? null : linkedStorage.getFluidHandler().orElse(null);
		IEnergyStorage energy = linkedStorage == null ? null : linkedStorage.getEnergyStorage().orElse(null);
		boolean changed = linkedInventory != inventory || linkedUpgrades != upgrades || linkedFluidHandler != fluid || linkedEnergyStorage != energy;
		linkedInventory = inventory;
		linkedUpgrades = upgrades;
		linkedFluidHandler = fluid;
		linkedEnergyStorage = energy;
		return changed;
	}

	@Override
	public Optional<IStorageFluidHandler> getFluidHandler() {
		return linkedStorage == null ? Optional.empty() : linkedStorage.getFluidHandler();
	}

	@Override
	public Optional<IEnergyStorage> getEnergyStorage() {
		return linkedStorage == null ? Optional.empty() : linkedStorage.getEnergyStorage();
	}

	void setLinkedStorageEndpoint(@Nullable LinkedStorageEndpointData linkedStorageEndpoint, @Nullable LinkedStorageEndpointRole linkedStorageEndpointRole) {
		this.linkedStorageEndpoint = linkedStorageEndpoint;
		this.linkedStorageEndpointRole = linkedStorageEndpointRole;
	}

	@Override
	public Optional<LinkedStorageEndpointData> getLinkedStorageEndpoint() {
		return Optional.ofNullable(linkedStorageEndpoint);
	}

	@Override
	public Optional<LinkedStorageEndpointRole> getLinkedStorageEndpointRole() {
		return Optional.ofNullable(linkedStorageEndpointRole);
	}

	boolean isLinkedStorage() {
		return linkedStorage != null;
	}

	protected Optional<IStorageWrapper> getLinkedStorage() {
		return Optional.ofNullable(linkedStorage);
	}

	void clearCanonicalStorageData() {
		contentsNbt = new CompoundTag();
		settingsNbt = new CompoundTag();
		settingsHandler.reloadFrom(settingsNbt);
		contentsUuid = null;
		numberOfInventorySlots = 0;
		numberOfUpgradeSlots = -1;
		sortBy = SortBy.NAME;
		inventoryHandler = null;
		upgradeHandler = null;
		inventoryIOHandler = null;
	}

	void synchronizeLinkedRenderInfo(CompoundTag renderInfo) {
		renderInfo = renderInfo.copy();
		renderInfo.remove("tanks");
		renderInfo.remove("battery");
		if (renderInfoNbt.equals(renderInfo)) {
			return;
		}
		renderInfoNbt = renderInfo.copy();
		this.renderInfo.deserializeFrom(renderInfoNbt);
	}

	CompoundTag getRenderInfoNbt() {
		return renderInfoNbt.copy();
	}
}
