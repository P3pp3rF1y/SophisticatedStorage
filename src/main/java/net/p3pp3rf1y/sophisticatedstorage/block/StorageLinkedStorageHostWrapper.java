package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.api.InventoryLayout;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SortBy;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointProvider;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageVirtualHost;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageSnapshotProfile;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedcore.settings.itemdisplay.ItemDisplaySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.IJukeboxPlaybackLocationProvider;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.JukeboxPlaybackLocation;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class StorageLinkedStorageHostWrapper extends StorageWrapper
		implements
			ILinkedStorageVirtualHost,
			ILinkedStorageEndpointProvider,
			IJukeboxPlaybackLocationProvider {
	public static final Identifier FACTORY_ID = SophisticatedStorage.getIdentifier("storage");
	static final String STANDARD_COMPATIBILITY_KEY = "standard";
	private static final Set<String> PREVIEW_STORAGE_TYPES = Set.of(BarrelBlockEntity.STORAGE_TYPE, ChestBlockEntity.STORAGE_TYPE,
			ShulkerBoxBlockEntity.STORAGE_TYPE, LimitedBarrelBlockEntity.STORAGE_TYPE);

	private final ILinkedStorageContents contents;
	private StorageLinkedStorageVirtualCarrier virtualCarrier;
	@Nullable
	private final LinkedStorageEndpointData linkedStorageEndpoint;
	@Nullable
	private final LinkedStorageEndpointRole linkedStorageEndpointRole;

	public static StorageLinkedStorageHostWrapper create(ILinkedStorageContents contents, CompoundTag virtualCarrier) {
		return new StorageLinkedStorageHostWrapper(contents, readVirtualCarrier(contents, virtualCarrier), null, null);
	}

	public static boolean isValidPreview(ILinkedStorageContents contents, CompoundTag virtualCarrier) {
		return StorageLinkedStorageVirtualCarrier.decode(virtualCarrier).filter(carrier -> isValidPreviewLayout(contents, carrier)).isPresent();
	}

	public static StorageLinkedStorageHostWrapper create(ILinkedStorageContents contents, CompoundTag virtualCarrier,
			LinkedStorageEndpointData linkedStorageEndpoint, LinkedStorageEndpointRole linkedStorageEndpointRole) {
		return new StorageLinkedStorageHostWrapper(contents, readVirtualCarrier(contents, virtualCarrier), linkedStorageEndpoint, linkedStorageEndpointRole);
	}

	private static StorageLinkedStorageVirtualCarrier readVirtualCarrier(ILinkedStorageContents contents, CompoundTag tag) {
		StorageLinkedStorageVirtualCarrier carrier = StorageLinkedStorageVirtualCarrier.fromTag(tag);
		if (contents.isDetached() && !isValidPreviewLayout(contents, carrier)) {
			throw new IllegalArgumentException("Invalid linked storage preview policy or layout");
		}
		return carrier;
	}

	private static boolean isValidPreviewLayout(ILinkedStorageContents contents, StorageLinkedStorageVirtualCarrier carrier) {
		boolean limitedBarrel = LimitedBarrelBlockEntity.STORAGE_TYPE.equals(carrier.storageType());
		int chestMultiplier = ChestBlockEntity.STORAGE_TYPE.equals(carrier.storageType()) ? 2 : 1;
		int maxInventorySlots = limitedBarrel ? 4 : Config.Server.StorageConfig.MAX_INVENTORY_SLOTS * chestMultiplier;
		int maxUpgradeSlots = limitedBarrel
				? Config.Server.LimitedBarrelConfig.MAX_UPGRADE_SLOTS
				: Config.Server.StorageConfig.MAX_UPGRADE_SLOTS * chestMultiplier;
		int maxMultiplier = limitedBarrel ? Config.Server.LimitedBarrelConfig.MAX_BASE_SLOT_LIMIT_MULTIPLIER : 1;
		return PREVIEW_STORAGE_TYPES.contains(carrier.storageType()) && carrier.inventorySlots() >= 1 && carrier.inventorySlots() <= maxInventorySlots
				&& carrier.upgradeSlots() >= 0 && carrier.upgradeSlots() <= maxUpgradeSlots
				&& contents.contents().upgrades().stacks().size() <= carrier.upgradeSlots() && carrier.baseStackSizeMultiplier() >= 1
				&& carrier.baseStackSizeMultiplier() <= maxMultiplier && contents.getColumnsTaken() >= 0
				&& contents.getColumnsTaken() < InventoryLayout.getBaseColumns(carrier.inventorySlots())
				&& contents.contents().hasValidPreviewPartitions(carrier.inventorySlots());
	}
	public static CompoundTag applyClientSnapshotProfile(CompoundTag virtualCarrier, Component groupName, int inventorySlots, int upgradeSlots) {
		return StorageLinkedStorageVirtualCarrier.fromTag(virtualCarrier).withSnapshotProfile(groupName, inventorySlots, upgradeSlots).toTag();
	}

	private StorageLinkedStorageHostWrapper(ILinkedStorageContents contents, StorageLinkedStorageVirtualCarrier virtualCarrier,
			@Nullable LinkedStorageEndpointData linkedStorageEndpoint, @Nullable LinkedStorageEndpointRole linkedStorageEndpointRole) {
		super(() -> contents::markChanged, contents::markRenderDirty, contents::markChanged, virtualCarrier.numberOfDisplayItems(),
				virtualCarrier.tracksCountsAndFillRatios());
		this.contents = contents;
		setUpgradeCachesInvalidatedHandler(contents::onHandlersInvalidated);
		this.virtualCarrier = virtualCarrier;
		this.linkedStorageEndpoint = linkedStorageEndpoint;
		this.linkedStorageEndpointRole = linkedStorageEndpointRole;
		loadCanonicalData(contents.contents(), getDefaultNumberOfInventorySlots(), getDefaultNumberOfUpgradeSlots(), contents.getColumnsTaken());
		synchronizeLinkedRenderData(virtualCarrier.renderData());
		refreshRenderData();
	}

	@Override
	protected void onUpgradeRefresh() {
		// A virtual host has no physical block state to update.
	}

	@Override
	protected void onRenderDataSerialized(RenderData renderData) {
		virtualCarrier = virtualCarrier.withRenderData(renderData);
	}

	@Override
	public Optional<UUID> getContentsUuid() {
		return Optional.of(contents.groupId());
	}

	@Override
	public Optional<LinkedStorageEndpointData> getLinkedStorageEndpoint() {
		return Optional.ofNullable(linkedStorageEndpoint);
	}

	@Override
	public Optional<LinkedStorageEndpointRole> getLinkedStorageEndpointRole() {
		return Optional.ofNullable(linkedStorageEndpointRole);
	}

	@Override
	public int getDefaultNumberOfInventorySlots() {
		return virtualCarrier.inventorySlots();
	}

	@Override
	protected boolean isAllowedInStorage(ItemResource resource) {
		if (!getStorageType().equals(ShulkerBoxBlockEntity.STORAGE_TYPE)) {
			return true;
		}
		Block block = Block.byItem(resource.getItem());
		return !(block instanceof ShulkerBoxBlock) && !(block instanceof net.minecraft.world.level.block.ShulkerBoxBlock)
				&& !Config.SERVER.shulkerBoxDisallowedItems.isItemDisallowed(resource.getItem());
	}

	@Override
	public int getDefaultNumberOfUpgradeSlots() {
		return virtualCarrier.upgradeSlots();
	}

	@Override
	public int getBaseStackSizeMultiplier() {
		return virtualCarrier.baseStackSizeMultiplier();
	}

	@Override
	public String getStorageType() {
		return virtualCarrier.storageType();
	}

	@Override
	public Component getDisplayName() {
		return Component.literal(virtualCarrier.displayName());
	}

	@Override
	public void onLinkedStorageContentsChanged() {
		loadCanonicalData(contents.contents(), getDefaultNumberOfInventorySlots(), getDefaultNumberOfUpgradeSlots(), contents.getColumnsTaken());
		refreshRenderData();
	}

	@Override
	public void onLinkedStorageLayoutChanged() {
		onLinkedStorageContentsChanged();
	}

	@Override
	public void onVirtualCarrierChanged(CompoundTag virtualCarrier) {
		this.virtualCarrier = StorageLinkedStorageVirtualCarrier.fromTag(virtualCarrier);
		synchronizeLinkedRenderData(this.virtualCarrier.renderData());
		loadCanonicalData(contents.contents(), getDefaultNumberOfInventorySlots(), getDefaultNumberOfUpgradeSlots(), contents.getColumnsTaken());
	}

	@Override
	public void setColumnsTaken(int columnsTaken, boolean hasChanged) {
		contents.setColumnsTaken(columnsTaken);
	}

	@Override
	public int getColumnsTaken() {
		return contents.getColumnsTaken();
	}

	@Override
	public SortBy getSortBy() {
		return contents.getSortBy();
	}

	@Override
	public void setSortBy(SortBy sortBy) {
		contents.setSortBy(sortBy);
	}

	@Override
	public Optional<CompoundTag> getVirtualCarrierSnapshot() {
		return Optional.of(virtualCarrier.toTag());
	}

	@Override
	public Optional<Component> getLinkedStorageDisplayName() {
		return Optional.of(getDisplayName());
	}

	@Override
	public Optional<LinkedStorageSnapshotProfile> getLinkedStorageSnapshotProfile() {
		return Optional.of(new LinkedStorageSnapshotProfile(getDisplayName(), getInventoryHandler().size(), getUpgradeHandler().size(), getColumnsTaken()));
	}

	@Override
	public Optional<JukeboxPlaybackLocation> getJukeboxPlaybackLocation(ServerLevel initiatingLevel) {
		return StorageLinkedStorageJukeboxPlaybackAnchors.getPlaybackLocation(initiatingLevel, contents.groupId());
	}

	public static CompoundTag createVirtualCarrier(StorageBlockEntity storageBlockEntity) {
		return StorageLinkedStorageVirtualCarrier.from(storageBlockEntity).toTag();
	}

	public static CompoundTag createVirtualCarrier(ItemStack stack, net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper storageWrapper) {
		return new StorageLinkedStorageVirtualCarrier(storageWrapper.getStorageType(), getCompatibilityKey(stack), stack.getHoverName().getString(),
				storageWrapper.getInventoryHandler().size(), storageWrapper.getUpgradeHandler().size(), storageWrapper.getBaseStackSizeMultiplier(),
				storageWrapper.getRenderDataHandler().getData()).toTag();
	}

	public void persistCanonicalContents() {
		contents.setContents(contents.groupId(), contents.contents().copy());
	}

	public static String getCompatibilityKey(StorageBlockEntity storageBlockEntity) {
		if (storageBlockEntity instanceof LimitedBarrelBlockEntity && storageBlockEntity.getBlockState().getBlock() instanceof LimitedBarrelBlock block) {
			return "limited:" + block.getNumberOfInventorySlots();
		}
		return STANDARD_COMPATIBILITY_KEY;
	}

	public static String getCompatibilityKey(ItemStack stack) {
		if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof LimitedBarrelBlock block) {
			return "limited:" + block.getNumberOfInventorySlots();
		}
		return STANDARD_COMPATIBILITY_KEY;
	}

	public static String getCompatibilityKey(CompoundTag virtualCarrier) {
		return StorageLinkedStorageVirtualCarrier.fromTag(virtualCarrier).compatibilityKey();
	}

	public static CompoundTag withDisplayName(CompoundTag virtualCarrier, Component displayName) {
		return StorageLinkedStorageVirtualCarrier.fromTag(virtualCarrier).withDisplayName(displayName).toTag();
	}

	private void refreshRenderData() {
		getSettingsHandler().getTypeCategory(ItemDisplaySettingsCategory.class).itemsChanged();
	}

	private void synchronizeLinkedRenderData(RenderData renderData) {
		getRenderDataHandler().reloadFrom(renderData);
	}
}
