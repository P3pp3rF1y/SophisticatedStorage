package net.p3pp3rf1y.sophisticatedstorage.compat.sb;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackLinkedStorageHostWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackSettingsHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.IBackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;
import net.p3pp3rf1y.sophisticatedbackpacks.settings.BackpackMainSettingsContainer;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SettingsContainerMenu;
import net.p3pp3rf1y.sophisticatedcore.compat.ICompat;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostFactories;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedcore.settings.ISettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.settings.SettingsContainerBase;
import net.p3pp3rf1y.sophisticatedcore.settings.main.MainSettingsCategory;
import net.p3pp3rf1y.sophisticatedstorage.block.BarrelMaterial;
import net.p3pp3rf1y.sophisticatedstorage.block.DecorationTableBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageLinkedStorageHostWrapper;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.DecorationTableInputSlotPreview;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.StorageSettingsContainerMenu;
import net.p3pp3rf1y.sophisticatedstorage.util.DecorationHelper;

import java.util.List;
import java.util.Map;

public class SBCompat implements ICompat {
	@Override
	public void setup() {
		LinkedStorageHostFactories.registerCompatibility(StorageLinkedStorageHostWrapper.FACTORY_ID, BackpackLinkedStorageHostWrapper.FACTORY_ID);
		StorageSettingsContainerMenu.registerCanonicalFactoryResolver(new StorageSettingsContainerMenu.CanonicalFactoryResolver() {
			@Override
			public <C extends ISettingsCategory<?, ?>, T extends SettingsContainerBase<C>> SettingsContainerMenu.ISettingsContainerFactory<C, T> resolve(
					IStorageWrapper wrapper, String name, SettingsContainerMenu.ISettingsContainerFactory<C, T> defaultFactory) {
				if (name.equals(MainSettingsCategory.NAME) && wrapper.getSettingsHandler() instanceof BackpackSettingsHandler) {
					// noinspection unchecked
					return (SettingsContainerMenu.ISettingsContainerFactory<C, T>) (SettingsContainerMenu.ISettingsContainerFactory<MainSettingsCategory, BackpackMainSettingsContainer>) BackpackMainSettingsContainer::new;
				}
				return defaultFactory;
			}
		});
		DecorationTableInputSlotPreview.registerPreviewStack(() -> new ItemStack(ModItems.BACKPACK.get()));
		registerSleepingBagDecorator();
		registerBackpackDecorator();
	}

	private static void registerSleepingBagDecorator() {
		DecorationTableInputSlotPreview.registerPreviewStack(() -> new ItemStack(ModItems.SLEEPING_UPGRADE.get()));
		DecorationTableBlockEntity.registerItemDecorator(item -> item == ModItems.SLEEPING_UPGRADE.get() || item == ModItems.SLEEPING_BAG_PREVIEW.get(),
				new DecorationTableBlockEntity.IItemDecorator() {
					@Override
					public boolean supportsMaterials(ItemResource input) {
						return false;
					}

					@Override
					public boolean supportsTints(ItemResource input) {
						return !input.has(ModDataComponents.SLEEPING_BAG_DEPLOYMENT);
					}

					@Override
					public boolean supportsAccentTint(ItemResource input) {
						return false;
					}

					@Override
					public boolean supportsTopInnerTrim(ItemResource input) {
						return false;
					}

					@Override
					public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, Identifier> materialsToApply) {
						return ItemStack.EMPTY;
					}

					@Override
					public DecorationTableBlockEntity.TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
						int original = SleepingUpgradeItem.getColor(input);
						boolean preview = input.is(ModItems.SLEEPING_BAG_PREVIEW.get());
						if (input.has(ModDataComponents.SLEEPING_BAG_DEPLOYMENT) || !preview && (mainColorToSet == -1 || mainColorToSet == original)) {
							return DecorationTableBlockEntity.TintDecorationResult.EMPTY;
						}
						ItemStack result = input.copyWithCount(1);
						if (mainColorToSet != -1) {
							SleepingUpgradeItem.setColor(result, mainColorToSet);
						}
						return new DecorationTableBlockEntity.TintDecorationResult(result,
								DecorationHelper.getDyePartsNeeded(mainColorToSet, -1, original, -1, 24, 0));
					}

					@Override
					public List<ItemStack> getPreviewStackInputs(ItemStack input, boolean materialsInCraftingSlots) {
						ItemStack preview = new ItemStack(ModItems.SLEEPING_BAG_PREVIEW.get());
						SleepingUpgradeItem.setColor(preview, SleepingUpgradeItem.getColor(input));
						return List.of(preview);
					}

					@Override
					public List<ItemStack> getPreviewVariants(ItemStack decoratedPreview) {
						ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
						SleepingUpgradeItem.setColor(upgrade, SleepingUpgradeItem.getColor(decoratedPreview));
						ItemStack backpack = new ItemStack(ModItems.BACKPACK.get());
						backpack.set(ModCoreDataComponents.RENDER_DATA, RenderData.EMPTY.withUpgradeItems(List.of(upgrade)));
						return List.of(decoratedPreview, backpack);
					}
				});
	}

	private static void registerBackpackDecorator() {
		DecorationTableBlockEntity.registerItemDecorator(item -> item instanceof BackpackItem, new DecorationTableBlockEntity.IItemDecorator() {
			@Override
			public boolean supportsMaterials(ItemResource input) {
				return false;
			}

			@Override
			public boolean supportsTints(ItemResource input) {
				return true;
			}

			@Override
			public boolean supportsTopInnerTrim(ItemResource input) {
				return false;
			}

			@Override
			public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, Identifier> materialsToApply) {
				return ItemStack.EMPTY;
			}

			@Override
			public DecorationTableBlockEntity.TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
				if (colorsTransparentOrSameAs(input, mainColorToSet, accentColorToSet)) {
					return DecorationTableBlockEntity.TintDecorationResult.EMPTY;
				}

				ItemStack result = input.copyWithCount(1);

				IBackpackWrapper backpackWrapper = BackpackWrapper.fromStack(result);
				int originalMainColor = backpackWrapper.getMainColor();
				int originalAccentColor = backpackWrapper.getAccentColor();

				backpackWrapper.setColors(mainColorToSet, accentColorToSet);
				return new DecorationTableBlockEntity.TintDecorationResult(result,
						DecorationHelper.getDyePartsNeeded(mainColorToSet, accentColorToSet, originalMainColor, originalAccentColor, 20, 4));
			}

			private boolean colorsTransparentOrSameAs(ItemStack backpack, int mainColorToSet, int accentColorToSet) {
				IBackpackWrapper backpackWrapper = BackpackWrapper.fromStack(backpack);
				return (mainColorToSet == -1 || mainColorToSet == backpackWrapper.getMainColor())
						&& (accentColorToSet == -1 || accentColorToSet == backpackWrapper.getAccentColor());
			}
		});
	}
}
