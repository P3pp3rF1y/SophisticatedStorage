package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.neoforged.fml.loading.FMLEnvironment;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.TranslationHelper;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.util.GenericWoodStorageHelper;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

public class WoodStorageBlockItem extends StorageBlockItem {

	public WoodStorageBlockItem(Block block, Properties properties) {
		super(block, properties);
	}

	public static void setPacked(ItemStack storageStack, boolean packed) {
		storageStack.set(ModDataComponents.PACKED, packed);
	}

	public static boolean isPacked(ItemStack storageStack) {
		return storageStack.getOrDefault(ModDataComponents.PACKED, false);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay tooltipDisplay, Consumer<Component> tooltipAdder,
			TooltipFlag tooltipFlag) {
		super.appendHoverText(stack, context, tooltipDisplay, tooltipAdder, tooltipFlag);
		if (isPacked(stack) || StorageBlockEntity.hasLinkedStorageEndpoint(stack)) {
			if (tooltipFlag.isAdvanced()) {
				HolderLookup.Provider registries = context.registries();
				if (registries != null && isPacked(stack)) {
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
	}

	@Override
	public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
		if (!isPacked(stack) && !StorageBlockEntity.hasLinkedStorageEndpoint(stack)) {
			return Optional.empty();
		}

		if (FMLEnvironment.getDist().isClient()) {
			return Optional.ofNullable(StorageItemClient.getTooltipImage(stack));
		}
		return Optional.empty();
	}

	@Override
	public void setMainColor(ItemStack storageStack, int mainColor) {
		super.setMainColor(storageStack, mainColor);
	}

	@Override
	public void setAccentColor(ItemStack storageStack, int accentColor) {
		super.setAccentColor(storageStack, accentColor);
	}

	public static Optional<WoodType> getWoodType(DataComponentHolder componentHolder) {
		return getWoodTypeName(componentHolder).map(GenericWoodStorageHelper::getWoodTypeByName);
	}

	public static Optional<String> getWoodTypeName(DataComponentHolder componentHolder) {
		return Optional.ofNullable(componentHolder.get(ModDataComponents.WOOD_TYPE));
	}

	public static ItemStack setWoodType(ItemStack storageStack, WoodType woodType) {
		return setWoodTypeName(storageStack, woodType.name());
	}

	public static ItemStack setWoodTypeName(ItemStack storageStack, String woodTypeName) {
		storageStack.set(ModDataComponents.WOOD_TYPE, woodTypeName);
		return storageStack;
	}

	@Override
	public Component getName(ItemStack stack) {
		return getDisplayName(getDescriptionId(), isFullyTinted(stack) ? null : getWoodType(stack).orElse(null));
	}

	private static boolean isFullyTinted(ItemStack stack) {
		return getMainColorFromComponentHolder(stack).isPresent() && getAccentColorFromComponentHolder(stack).isPresent();
	}

	public static Component getDisplayName(String descriptionId, @Nullable WoodType woodType) {
		if (woodType == null) {
			return Component.translatable(descriptionId, "", "");
		}
		return Component.translatable(descriptionId, GenericWoodStorageHelper.getWoodDisplayName(woodType), " ");
	}
}
