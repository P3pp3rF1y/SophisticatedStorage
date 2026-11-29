package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedcore.util.NBTHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.*;

import javax.annotation.Nullable;

import java.util.Optional;
import java.util.UUID;

@SuppressWarnings("PMD.UnnecessaryImport")
public class StackStorageWrapper extends StorageWrapper {
	private static final String CONTENTS_TAG = "contents";
	private final ItemStack storageStack;
	private final boolean preview;

	public StackStorageWrapper(ItemStack storageStack) {
		this(storageStack, false);
	}

	private StackStorageWrapper(ItemStack storageStack, boolean preview) {
		super(() -> () -> {
		}, () -> {
		}, () -> {
		});
		this.storageStack = storageStack;
		this.preview = preview;
	}

	static StackStorageWrapper fromStackForPreview(ItemStack stack) {
		// Loading legacy slot data may normalize NBT. Keep all preview work off the live stack.
		return new StackStorageWrapper(stack.copy(), true);
	}

	public void ensureContentsUuid() {
		if (contentsUuid == null) {
			setContentsUuid(UUID.randomUUID());
		}
	}

	private UUID getNewUuid() {
		UUID newUuid = UUID.randomUUID();
		setContentsUuid(newUuid);
		return newUuid;
	}

	@Override
	public Optional<UUID> getContentsUuid() {
		Optional<UUID> linkedStorageGroupId = getLinkedStorageGroupId();
		if (linkedStorageGroupId.isPresent()) {
			return linkedStorageGroupId;
		}
		if (contentsUuid != null) {
			return Optional.of(contentsUuid);
		}
		return NBTHelper.getUniqueId(storageStack, "uuid").map(uuid -> {
			setContentsUuid(uuid);
			return uuid;
		});
	}

	public boolean hasContents() {
		return getLinkedStorageGroupId().isPresent() || StorageBlockItem.getEntityWrapperTagFromStack(storageStack).isPresent() || contentsUuid != null;
	}

	@Override
	public void setContentsUuid(@Nullable UUID contentsUuid) {
		if (getLinkedStorageGroupId().isPresent()) {
			return;
		}
		super.setContentsUuid(contentsUuid);
		if (contentsUuid != null) {
			NBTHelper.setUniqueId(storageStack, "uuid", contentsUuid);
			ItemContentsStorage itemContentsStorage = ItemContentsStorage.get();
			CompoundTag storageContents = itemContentsStorage.getOrCreateStorageContents(contentsUuid);
			if (!storageContents.contains(StorageBlockEntity.STORAGE_WRAPPER_TAG)) {
				CompoundTag storageWrapperTag = new CompoundTag();
				storageWrapperTag.put(CONTENTS_TAG, new CompoundTag());
				storageContents.put(StorageBlockEntity.STORAGE_WRAPPER_TAG, storageWrapperTag);
			}

			onContentsNbtUpdated();
		}
	}

	@Override
	protected CompoundTag getContentsNbt() {
		Optional<CompoundTag> linkedStorageContents = getLinkedStorageContents();
		if (linkedStorageContents.isPresent()) {
			return linkedStorageContents.get();
		}
		if (getLinkedStorageGroupId().isPresent()) {
			return new CompoundTag();
		}
		return StorageBlockItem.getEntityWrapperTagFromStack(storageStack).map(wrapperTag -> wrapperTag.getCompound(CONTENTS_TAG)).orElseGet(() -> {
			if (preview) {
				return super.getContentsNbt();
			}
			if (contentsUuid == null) {
				contentsUuid = getNewUuid();
			}
			return ItemContentsStorage.get().getOrCreateStorageContents(contentsUuid).getCompound(StorageBlockEntity.STORAGE_WRAPPER_TAG)
					.getCompound(CONTENTS_TAG);
		});
	}

	private Optional<UUID> getLinkedStorageGroupId() {
		return Optional.ofNullable(LinkedStorageStackData.getEndpoint(storageStack)).map(LinkedStorageEndpointData::groupId);
	}

	private Optional<CompoundTag> getLinkedStorageContents() {
		return getLinkedStorageGroupId().flatMap(groupId -> ClientLinkedStorageContents.getContents(groupId))
				.map(contents -> contents.getContents().getCompound(CONTENTS_TAG));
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
	protected void loadSlotNumbers(CompoundTag tag) {
		if (getLinkedStorageGroupId().isPresent()) {
			super.loadSlotNumbers(tag);
			return;
		}
		StorageBlockItem.getEntityWrapperTagFromStack(storageStack).ifPresentOrElse(wrapperTag -> {
			numberOfInventorySlots = wrapperTag.getInt(StorageWrapper.NUMBER_OF_INVENTORY_SLOTS_TAG);
			numberOfUpgradeSlots = wrapperTag.getInt(StorageWrapper.NUMBER_OF_UPGRADE_SLOTS_TAG);
			promoteSlotNumbersToDefaults();
			StorageBlockItem.setNumberOfInventorySlots(storageStack, numberOfInventorySlots);
			StorageBlockItem.setNumberOfUpgradeSlots(storageStack, numberOfUpgradeSlots);
		}, () -> {
			numberOfInventorySlots = StorageBlockItem.getNumberOfInventorySlots(storageStack);
			numberOfUpgradeSlots = StorageBlockItem.getNumberOfUpgradeSlots(storageStack);
		});

	}

	@Override
	public int getDefaultNumberOfUpgradeSlots() {
		return StorageBlockItem.getDefaultNumberOfUpgradeSlots(storageStack);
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
	protected boolean isAllowedInStorage(ItemStack stack) {
		if (!(storageStack.getItem() instanceof ShulkerBoxItem)) {
			return false;
		}

		Block block = Block.byItem(stack.getItem());
		return !(block instanceof ShulkerBoxBlock) && !(block instanceof net.minecraft.world.level.block.ShulkerBoxBlock)
				&& !Config.SERVER.shulkerBoxDisallowedItems.isItemDisallowed(stack.getItem());
	}

	@Override
	public void setColors(int mainColor, int accentColor) {
		NBTHelper.setInteger(storageStack, StorageWrapper.MAIN_COLOR_TAG, mainColor);
		NBTHelper.setInteger(storageStack, StorageWrapper.ACCENT_COLOR_TAG, accentColor);
		save();
	}

	@Override
	public int getMainColor() {
		return NBTHelper.getInt(storageStack, StorageWrapper.MAIN_COLOR_TAG).orElse(-1);
	}

	@Override
	public boolean hasMainColor() {
		return NBTHelper.hasTag(storageStack, StorageWrapper.MAIN_COLOR_TAG);
	}

	@Override
	public int getAccentColor() {
		return NBTHelper.getInt(storageStack, StorageWrapper.ACCENT_COLOR_TAG).orElse(-1);
	}

	@Override
	public boolean hasAccentColor() {
		return NBTHelper.hasTag(storageStack, StorageWrapper.ACCENT_COLOR_TAG);
	}

}
