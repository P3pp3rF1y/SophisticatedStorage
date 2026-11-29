package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.ValueInput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.inventory.StorageWrapperRepository;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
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
		super(() -> () -> {
		}, () -> {
		}, () -> {
		});
		this.preview = preview;
		setStorageStack(storageStack);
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

	static StackStorageWrapper fromStackForPreview(HolderLookup.Provider registries, ItemStack stack) {
		if (stack.has(ModCoreDataComponents.STORAGE_UUID) || StorageBlockEntity.getLinkedStorageEndpointData(stack).isPresent()) {
			return fromStack(registries, stack);
		}
		return new StackStorageWrapper(stack, true);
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
			onContentsUpdated();
		}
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
		if (contentsUuid != null) {
			ItemContentsStorage.get().setDirty();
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
