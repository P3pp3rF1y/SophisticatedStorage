package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.SidedThreadGroups;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.api.InventoryLayout;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.inventory.StorageWrapperRepository;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.*;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

public class StackStorageWrapper extends StorageWrapper {
	private static final String CONTENTS_TAG = "contents";
	private ItemStack storageStack;
	private final boolean preview;

	public StackStorageWrapper(ItemStack storageStack) {
		this(storageStack, false);
	}

	private StackStorageWrapper(ItemStack storageStack, boolean preview) {
		super(() -> () -> markContentsChanged(storageStack, preview), () -> {
		}, () -> markContentsChanged(storageStack, preview));
		this.preview = preview;
		setStorageStack(storageStack);
	}

	private static void markContentsChanged(ItemStack stack, boolean preview) {
		UUID uuid = stack.get(ModCoreDataComponents.STORAGE_UUID);
		if (!preview && uuid != null) {
			ItemContentsStorage.get().markContentsChanged(uuid);
		}
	}

	public static StackStorageWrapper fromStack(HolderLookup.Provider registries, ItemStack stack) {
		StackStorageWrapper stackStorageWrapper = StorageWrapperRepository.getStorageWrapper(stack, StackStorageWrapper.class, StackStorageWrapper::new);
		Optional<LinkedStorageEndpointData> linkedStorageEndpoint = StorageBlockEntity.getLinkedStorageEndpointData(stack);
		if (linkedStorageEndpoint.isPresent()) {
			UUID groupId = linkedStorageEndpoint.get().groupId();
			ClientLinkedStorageContents.getContents(groupId).ifPresent(contents -> stackStorageWrapper.loadCanonicalData(contents.contents(),
					ClientLinkedStorageContents.getInventorySlots(groupId).orElseThrow(), ClientLinkedStorageContents.getUpgradeSlots(groupId).orElseThrow(),
					ClientLinkedStorageContents.getColumnsTaken(groupId).orElseThrow()));
			return stackStorageWrapper;
		}
		UUID uuid = stack.get(ModCoreDataComponents.STORAGE_UUID);
		if (uuid != null) {
			ItemContentsStorage itemContentsStorage = ItemContentsStorage.get();
			CompoundTag storageWrappertag = itemContentsStorage.getOrCreateAddtionalBeData(uuid).getCompoundOrEmpty(StorageBlockEntity.STORAGE_WRAPPER);
			ContainerContents contents = itemContentsStorage.getOrCreateContents(uuid);
			Tag contentsTag = ContainerContents.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), contents).getOrThrow();
			storageWrappertag.put(CONTENTS, contentsTag);
			stackStorageWrapper.deserialize(ValueIOHelper.inputFromCompoundTag(registries, storageWrappertag));
			stackStorageWrapper.setContentsUuid(uuid); // setting here because client side the uuid isn't in contentsnbt before this data is synced from server
														// and it would create a new one otherwise
		}

		return stackStorageWrapper;
	}

	public static IStorageWrapper fromStackForPreview(HolderLookup.Provider registries, ItemStack stack) {
		if (FMLEnvironment.getDist().isClient() && Thread.currentThread().getThreadGroup() != SidedThreadGroups.SERVER) {
			return StorageItemClient.getPreview(registries, stack);
		}
		return createPreview(registries, stack);
	}

	public static IStorageWrapper createPreview(HolderLookup.Provider registries, ItemStack stack) {
		Optional<LinkedStorageEndpointData> endpoint = StorageBlockEntity.getLinkedStorageEndpointData(stack);
		if (endpoint.isPresent()) {
			UUID groupId = endpoint.get().groupId();
			return ClientLinkedStorageContents.resolvePreviewHost(groupId).orElse(NoopStorageWrapper.INSTANCE);
		}
		UUID uuid = stack.get(ModCoreDataComponents.STORAGE_UUID);
		CompoundTag metadata = new CompoundTag();
		ContainerContents contents = new ContainerContents();
		if (uuid != null) {
			ItemContentsStorage data = ItemContentsStorage.get();
			metadata = data.findAdditionalBeData(uuid).flatMap(tag -> tag.getCompound(StorageBlockEntity.STORAGE_WRAPPER)).orElseGet(CompoundTag::new);
			contents = data.findContents(uuid).orElseGet(ContainerContents::new);
		}
		int defaultInventorySlots = StorageBlockItem.getDefaultNumberOfInventorySlots(stack);
		int defaultUpgradeSlots = StorageBlockItem.getDefaultNumberOfUpgradeSlots(stack);
		int storedInventorySlots = stack.getOrDefault(ModCoreDataComponents.NUMBER_OF_INVENTORY_SLOTS, defaultInventorySlots);
		int storedUpgradeSlots = stack.getOrDefault(ModCoreDataComponents.NUMBER_OF_UPGRADE_SLOTS, defaultUpgradeSlots);
		if (!isValidLayoutField(metadata, NUMBER_OF_INVENTORY_SLOTS) || !isValidLayoutField(metadata, NUMBER_OF_UPGRADE_SLOTS)
				|| !isValidLayoutField(metadata, "columnsTaken")) {
			return NoopStorageWrapper.INSTANCE;
		}
		int declaredInventorySlots = metadata.getInt(NUMBER_OF_INVENTORY_SLOTS).orElse(storedInventorySlots);
		int declaredUpgradeSlots = metadata.getInt(NUMBER_OF_UPGRADE_SLOTS).orElse(storedUpgradeSlots);
		int inventorySlots = Math.max(declaredInventorySlots, defaultInventorySlots);
		int upgradeSlots = Math.max(declaredUpgradeSlots, defaultUpgradeSlots);
		int columnsTaken = metadata.getInt("columnsTaken").orElse(0);
		if (!isValidPreviewLayout(stack, storedInventorySlots, storedUpgradeSlots, columnsTaken)
				|| !isValidPreviewLayout(stack, declaredInventorySlots, declaredUpgradeSlots, columnsTaken)
				|| !isValidPreviewLayout(stack, inventorySlots, upgradeSlots, columnsTaken) || contents.upgrades().stacks().size() > declaredUpgradeSlots
				|| !contents.hasValidPreviewPartitions(inventorySlots)) {
			return NoopStorageWrapper.INSTANCE;
		}
		StackStorageWrapper wrapper = new StackStorageWrapper(stack.copy(), true);
		metadata = metadata.copy();
		metadata.remove(CONTENTS);
		wrapper.deserialize(ValueIOHelper.inputFromCompoundTag(registries, metadata));
		wrapper.loadCanonicalData(contents.copy(), inventorySlots, upgradeSlots, columnsTaken);
		wrapper.contentsUuid = uuid;
		return wrapper;
	}

	private static boolean isValidLayoutField(CompoundTag metadata, String key) {
		return !metadata.contains(key) || metadata.get(key) instanceof IntTag;
	}

	private static boolean isValidPreviewLayout(ItemStack stack, int inventorySlots, int upgradeSlots, int columnsTaken) {
		Block block = Block.byItem(stack.getItem());
		boolean limited = block instanceof LimitedBarrelBlock;
		int chestMultiplier = block instanceof ChestBlock ? 2 : 1;
		int maxInventorySlots = limited ? 4 : Config.Server.StorageConfig.MAX_INVENTORY_SLOTS * chestMultiplier;
		int maxUpgradeSlots = limited ? Config.Server.LimitedBarrelConfig.MAX_UPGRADE_SLOTS : Config.Server.StorageConfig.MAX_UPGRADE_SLOTS * chestMultiplier;
		return inventorySlots >= 1 && inventorySlots <= maxInventorySlots && upgradeSlots >= 0 && upgradeSlots <= maxUpgradeSlots && columnsTaken >= 0
				&& columnsTaken < InventoryLayout.getBaseColumns(inventorySlots);
	}

	public void ensureContentsUuid() {
		if (contentsUuid == null) {
			setContentsUuid(UUID.randomUUID());
		}

		ItemContentsStorage.get().getOrCreateAddtionalBeData(contentsUuid).getCompound(StorageBlockEntity.STORAGE_WRAPPER).orElseGet(() -> {
			CompoundTag storageWrapperTag = new CompoundTag();
			ItemContentsStorage.get().getOrCreateAddtionalBeData(contentsUuid).put(StorageBlockEntity.STORAGE_WRAPPER, storageWrapperTag);
			return storageWrapperTag;
		});
	}

	private UUID getNewUuid() {
		UUID newUuid = UUID.randomUUID();
		setContentsUuid(newUuid);
		return newUuid;
	}

	@Override
	public Optional<UUID> getContentsUuid() {
		Optional<LinkedStorageEndpointData> linkedStorageEndpoint = StorageBlockEntity.getLinkedStorageEndpointData(storageStack);
		if (linkedStorageEndpoint.isPresent()) {
			return linkedStorageEndpoint.map(LinkedStorageEndpointData::groupId);
		}
		return Optional.ofNullable(contentsUuid);
	}

	public boolean hasContents() {
		return contentsUuid != null;
	}

	@Override
	public void setContentsUuid(@Nullable UUID contentsUuid) {
		super.setContentsUuid(contentsUuid);
		if (contentsUuid != null) {
			storageStack.set(ModCoreDataComponents.STORAGE_UUID, contentsUuid);
			if (!preview) {
				StorageWrapperRepository.registerStorageWrapper(contentsUuid, this);
			}
			onContentsUpdated();
		}
	}

	@Override
	public void onContentsUpdated() {
		if (!preview && storageStack != null && contentsUuid != null && !storageStack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)) {
			UUID uuid = contentsUuid;
			ItemContentsStorage.get().findContents(uuid)
					.ifPresent(contents -> loadCanonicalData(contents, numberOfInventorySlots, numberOfUpgradeSlots, getColumnsTaken()));
			contentsUuid = uuid;
		}
		super.onContentsUpdated();
	}

	@Override
	public ContainerContents getContents() {
		if (StorageBlockEntity.getLinkedStorageEndpointData(storageStack).isPresent()) {
			return super.getContents();
		}
		if (preview) {
			return super.getContents();
		}
		if (contentsUuid == null) {
			contentsUuid = getNewUuid();
			setContentsUuid(contentsUuid);
		}
		return ItemContentsStorage.get().getOrCreateContents(contentsUuid);
	}

	@Override
	protected void onUpgradeRefresh() {
		// noop - there should be no upgrade refresh happening here
	}

	@Override
	protected void save() {
		if (!preview && contentsUuid != null) {
			ItemContentsStorage.get().markContentsChanged(contentsUuid);
		}
	}

	@Override
	public int getDefaultNumberOfInventorySlots() {
		return StorageBlockItem.getDefaultNumberOfInventorySlots(storageStack);
	}

	@Override
	protected void loadSlotNumbers(ValueInput in) {
		numberOfInventorySlots = Math.max(in.getIntOr(NUMBER_OF_INVENTORY_SLOTS, StorageBlockItem.getNumberOfInventorySlots(storageStack)),
				getDefaultNumberOfInventorySlots());
		numberOfUpgradeSlots = Math.max(in.getIntOr(NUMBER_OF_UPGRADE_SLOTS, StorageBlockItem.getNumberOfUpgradeSlots(storageStack)),
				getDefaultNumberOfUpgradeSlots());
		StorageBlockItem.setNumberOfInventorySlots(storageStack, numberOfInventorySlots);
		StorageBlockItem.setNumberOfUpgradeSlots(storageStack, numberOfUpgradeSlots);
	}

	@Override
	public int getDefaultNumberOfUpgradeSlots() {
		return StorageBlockItem.getDefaultNumberOfUpgradeSlots(storageStack);
	}

	protected void setStorageStack(ItemStack storageStack) {
		this.storageStack = storageStack;
	}

	@Override
	protected boolean isAllowedInStorage(ItemResource resource) {
		if (!(storageStack.getItem() instanceof ShulkerBoxItem)) {
			return false;
		}

		Block block = Block.byItem(resource.getItem());
		return !(block instanceof ShulkerBoxBlock) && !(block instanceof net.minecraft.world.level.block.ShulkerBoxBlock)
				&& !Config.SERVER.shulkerBoxDisallowedItems.isItemDisallowed(resource.getItem());
	}

	@Override
	public String getStorageType() {
		return "irrelevant"; // because this is only used when determining upgrade errors in gui which storage stacks can't have open
	}

	@Override
	public Component getDisplayName() {
		return Component.empty(); // because this is only used when determining upgrade errors in gui which storage stacks can't have open
	}

	@Override
	public void setColors(int mainColor, int accentColor) {
		storageStack.set(ModCoreDataComponents.MAIN_COLOR, mainColor);
		storageStack.set(ModCoreDataComponents.ACCENT_COLOR, accentColor);
		save();
	}

	@Override
	public int getMainColor() {
		return storageStack.getOrDefault(ModCoreDataComponents.MAIN_COLOR, -1);
	}

	@Override
	public boolean hasMainColor() {
		return storageStack.has(ModCoreDataComponents.MAIN_COLOR);
	}

	@Override
	public int getAccentColor() {
		return storageStack.getOrDefault(ModCoreDataComponents.ACCENT_COLOR, -1);
	}

	@Override
	public boolean hasAccentColor() {
		return storageStack.has(ModCoreDataComponents.ACCENT_COLOR);
	}

}
