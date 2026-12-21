package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.util.thread.SidedThreadGroups;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.p3pp3rf1y.sophisticatedcore.api.IStashStorageItem;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.TranslationHelper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.EnderLinkerItem;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.util.InventoryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;

import java.util.Optional;
import java.util.function.Consumer;

public class ShulkerBoxItem extends StorageBlockItem implements IStashStorageItem {
	public ShulkerBoxItem(Block block, Properties properties) {
		super(block, properties.stacksTo(1));
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay tooltipDisplay, Consumer<Component> tooltipAdder,
			TooltipFlag tooltipFlag) {
		super.appendHoverText(stack, context, tooltipDisplay, tooltipAdder, tooltipFlag);
		if (tooltipFlag.isAdvanced() && !StorageBlockEntity.hasLinkedStorageEndpoint(stack)) {
			HolderLookup.Provider registries = context.registries();
			if (registries != null) {
				StackStorageWrapper.fromStack(registries, stack).getContentsUuid()
						.ifPresent(uuid -> tooltipAdder.accept(Component.literal("UUID: " + uuid).withStyle(ChatFormatting.DARK_GRAY)));
			}
		}
		if (!Minecraft.getInstance().hasShiftDown()) {
			tooltipAdder.accept(Component
					.translatable(TranslationHelper.INSTANCE.translItemTooltip("storage") + ".press_for_contents",
							Component.translatable(TranslationHelper.INSTANCE.translItemTooltip("storage") + ".shift").withStyle(ChatFormatting.AQUA))
					.withStyle(ChatFormatting.GRAY));
		}
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		if (FMLEnvironment.getDist().isClient()) {
			return Optional.ofNullable(StorageItemClient.getTooltipImage(stack));
		}
		return Optional.empty();
	}

	@Override
	public boolean canFitInsideContainerItems() {
		return false;
	}

	@Override
	public void onDestroyed(ItemEntity itemEntity) {
		Level level = itemEntity.level();
		if (level.isClientSide()) {
			return;
		}
		ItemStack stack = itemEntity.getItem();
		if (StorageBlockEntity.hasLinkedStorageEndpoint(stack)) {
			return;
		}
		StackStorageWrapper storageWrapper = StackStorageWrapper.fromStack(level.registryAccess(), stack);
		InventoryHelper.dropItems(storageWrapper.getInventoryHandler(), level, itemEntity.getX(), itemEntity.getY(), itemEntity.getZ());
		InventoryHelper.dropItems(storageWrapper.getUpgradeHandler(), level, itemEntity.getX(), itemEntity.getY(), itemEntity.getZ());
	}

	@Override
	public Optional<TooltipComponent> getInventoryTooltip(ItemStack stack) {
		LinkedStorageTooltip linkedStorageTooltip = StorageBlockEntity.getLinkedStorageEndpointData(stack)
				.flatMap(endpoint -> StorageBlockEntity.getLinkedStorageEndpointRole(stack).map(role -> new LinkedStorageTooltip(role, endpoint.groupId())))
				.orElse(null);
		return Optional.of(new StorageContentsTooltip(stack, linkedStorageTooltip));
	}

	public int stash(HolderLookup.Provider registries, ItemStack storageStack, ItemResource resource, int amount, TransactionContext tx) {
		if (storageStack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)) {
			return StorageLinkedStorageResolver.resolveServerCanonicalHost(storageStack)
					.map(host -> host.getInventoryForUpgradeProcessing().insert(resource, amount, tx)).orElse(0);
		}
		StackStorageWrapper wrapper = StackStorageWrapper.fromStack(registries, storageStack);
		if (wrapper.getContentsUuid().isEmpty()) {
			wrapper.ensureContentsUuid();
		}
		return wrapper.getInventoryForUpgradeProcessing().insert(resource, amount, tx);
	}

	@Override
	public StashResult getItemStashable(HolderLookup.Provider registries, ItemStack storageStack, ItemStack stack) {
		IStorageWrapper wrapper = getStashWrapper(registries, storageStack);
		if (wrapper == NoopStorageWrapper.INSTANCE) {
			return StashResult.NO_SPACE;
		}

		try (Transaction tx = Transaction.openRoot()) {
			if (wrapper.getInventoryForUpgradeProcessing().insert(ItemResource.of(stack), stack.getCount(), tx) == 0) {
				return StashResult.NO_SPACE;
			}
		}
		if (wrapper.getInventoryHandler().getSlotTracker().getItems().contains(stack.getItem())
				|| wrapper.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class).matchesFilter(stack)) {
			return StashResult.MATCH_AND_SPACE;
		}

		return StashResult.SPACE;
	}

	private IStorageWrapper getStashWrapper(HolderLookup.Provider registries, ItemStack storageStack) {
		if (storageStack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)) {
			if (FMLEnvironment.getDist().isClient() && Thread.currentThread().getThreadGroup() != SidedThreadGroups.SERVER) {
				return StorageItemClient.getPreview(registries, storageStack);
			}
			return StorageLinkedStorageResolver.resolveServerCanonicalHost(storageStack).orElse(NoopStorageWrapper.INSTANCE);
		}
		return StackStorageWrapper.fromStackForPreview(registries, storageStack);
	}

	@Override
	public boolean overrideStackedOnOther(ItemStack storageStack, Slot slot, ClickAction action, Player player) {
		if (hasCreativeScreenContainerOpen(player) || storageStack.getCount() > 1 || !slot.mayPickup(player) || slot.getItem().isEmpty()
				|| slot.getItem().getItem() instanceof EnderLinkerItem || action != ClickAction.SECONDARY) {
			return super.overrideStackedOnOther(storageStack, slot, action, player);
		}

		ItemStack stackToStash = slot.getItem();
		int countToTake;
		try (Transaction tx = Transaction.openRoot()) {
			countToTake = stash(player.level().registryAccess(), storageStack, ItemResource.of(stackToStash), stackToStash.getCount(), tx);
		}
		if (countToTake > 0) {
			ItemStack takeResult = slot.safeTake(countToTake, countToTake, player);
			if (!takeResult.isEmpty()) {
				try (Transaction tx = Transaction.openRoot()) {
					stash(player.level().registryAccess(), storageStack, ItemResource.of(takeResult), takeResult.getCount(), tx);
					tx.commit();
				}
				return true;
			}
		}
		return super.overrideStackedOnOther(storageStack, slot, action, player);
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack storageStack, ItemStack otherStack, Slot slot, ClickAction action, Player player,
			SlotAccess carriedAccess) {
		if (hasCreativeScreenContainerOpen(player) || storageStack.getCount() > 1 || !slot.mayPlace(storageStack)
				|| otherStack.getItem() instanceof EnderLinkerItem || action != ClickAction.SECONDARY) {
			return super.overrideOtherStackedOnMe(storageStack, otherStack, slot, action, player, carriedAccess);
		}

		try (Transaction tx = Transaction.openRoot()) {
			int stashed = stash(player.level().registryAccess(), storageStack, ItemResource.of(otherStack), otherStack.getCount(), tx);
			if (stashed > 0) {
				tx.commit();
				carriedAccess.set(otherStack.copyWithCount(otherStack.getCount() - stashed));
				slot.set(storageStack);
				return true;
			}
		}

		return super.overrideOtherStackedOnMe(storageStack, otherStack, slot, action, player, carriedAccess);
	}

	private boolean hasCreativeScreenContainerOpen(Player player) {
		return player.level().isClientSide() && player.containerMenu instanceof CreativeModeInventoryScreen.ItemPickerMenu;
	}
}
