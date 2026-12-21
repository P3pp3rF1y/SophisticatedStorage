package net.p3pp3rf1y.sophisticatedstorage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.p3pp3rf1y.sophisticatedcore.upgrades.FilteredUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeCountLimitConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeGroup;
import net.p3pp3rf1y.sophisticatedcore.upgrades.alchemy.AlchemyUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.compacting.CompactingUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.cooking.AutoCookingUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.cooking.CookingUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.cooking.ICookingUpgrade;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.JukeboxUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.jukebox.JukeboxUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.magnet.MagnetUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.pump.PumpUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.stack.StackUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.stack.StackUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeConfig;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeConfig;
import net.p3pp3rf1y.sophisticatedstorage.block.BarrelBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.ChestBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.LimitedBarrelBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.ShulkerBoxBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.client.gui.StorageTranslationHelper;
import net.p3pp3rf1y.sophisticatedstorage.upgrades.compression.CompressionUpgradeConfig;
import net.p3pp3rf1y.sophisticatedstorage.upgrades.hopper.HopperUpgradeConfig;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import java.util.*;

public class Config {
	private Config() {
	}

	private static final String MAX_UPGRADES_MATCHER = "([a-z0-9_]+\\|[a-z0-9_/.-]+\\|\\d+)";
	private static final String REGISTRY_NAME_MATCHER = "([a-z0-9_.-]+:[a-z0-9_/.-]+)";

	public static final Client CLIENT;
	public static final ModConfigSpec CLIENT_SPEC;

	public static final Server SERVER;
	public static final ModConfigSpec SERVER_SPEC;
	public static final Common COMMON;
	public static final ModConfigSpec COMMON_SPEC;

	static {
		final Pair<Server, ModConfigSpec> serverSpec = new ModConfigSpec.Builder().configure(Server::new);
		SERVER_SPEC = serverSpec.getRight();
		SERVER = serverSpec.getLeft();
		final Pair<Client, ModConfigSpec> clientSpec = new ModConfigSpec.Builder().configure(Client::new);
		CLIENT_SPEC = clientSpec.getRight();
		CLIENT = clientSpec.getLeft();
		final Pair<Common, ModConfigSpec> commonSpec = new ModConfigSpec.Builder().configure(Common::new);
		COMMON_SPEC = commonSpec.getRight();
		COMMON = commonSpec.getLeft();
	}

	public static boolean isGenericWoodStorageModEnabled(String modId) {
		return !SERVER_SPEC.isLoaded() || SERVER.genericWoodStorageModIdsIsAllowList.get() == SERVER.genericWoodStorageModIds.get().contains(modId);
	}

	public static class Common {
		public final ModConfigSpec.BooleanValue dropPacked;

		public Common(ModConfigSpec.Builder builder) {
			dropPacked = builder.comment(
					"Determines whether chests / barrels are always dropped as packed with their contents when broken without the need to use packing tape",
					"Tanks drop packed when needed to keep the whole column together or retain upgrades and fluid containers that would otherwise drop separately")
					.define("dropPacked", false);
		}
	}

	public static class Client {
		public final ModConfigSpec.BooleanValue showHigherTierTintedVariants;
		public final ModConfigSpec.BooleanValue showSingleWoodVariantOnly;
		public final ModConfigSpec.BooleanValue showHigherTierGenericWoodVariants;

		public Client(ModConfigSpec.Builder builder) {
			showHigherTierTintedVariants = builder.comment(
					"Determines whether JEI and creative tab will show tinted storage items for iron and higher tiers. Can help with easily removing many of these items from there.")
					.worldRestart().define("showHigherTierTintedVariants", true);
			showSingleWoodVariantOnly = builder
					.comment("Determines whether JEI and creative tab will show only single wood variant of storage item per tier. Makes creative tab and .")
					.worldRestart().define("showSingleWoodVariantOnly", false);
			showHigherTierGenericWoodVariants = builder.comment(
					"Determines whether JEI and creative tab will show generic wood variants for copper and higher tiers. Can help with keeping these lists smaller when many compatible wood types are loaded.")
					.worldRestart().define("showHigherTierGenericWoodVariants", false);
		}
	}

	public static class Server {
		public final StorageConfig woodBarrel;
		public final StorageConfig copperBarrel;
		public final StorageConfig ironBarrel;
		public final StorageConfig goldBarrel;
		public final StorageConfig diamondBarrel;
		public final StorageConfig netheriteBarrel;

		public final LimitedBarrelConfig limitedBarrel1;
		public final LimitedBarrelConfig copperLimitedBarrel1;
		public final LimitedBarrelConfig ironLimitedBarrel1;
		public final LimitedBarrelConfig goldLimitedBarrel1;
		public final LimitedBarrelConfig diamondLimitedBarrel1;
		public final LimitedBarrelConfig netheriteLimitedBarrel1;

		public final LimitedBarrelConfig limitedBarrel2;
		public final LimitedBarrelConfig copperLimitedBarrel2;
		public final LimitedBarrelConfig ironLimitedBarrel2;
		public final LimitedBarrelConfig goldLimitedBarrel2;
		public final LimitedBarrelConfig diamondLimitedBarrel2;
		public final LimitedBarrelConfig netheriteLimitedBarrel2;

		public final LimitedBarrelConfig limitedBarrel3;
		public final LimitedBarrelConfig copperLimitedBarrel3;
		public final LimitedBarrelConfig ironLimitedBarrel3;
		public final LimitedBarrelConfig goldLimitedBarrel3;
		public final LimitedBarrelConfig diamondLimitedBarrel3;
		public final LimitedBarrelConfig netheriteLimitedBarrel3;

		public final LimitedBarrelConfig limitedBarrel4;
		public final LimitedBarrelConfig copperLimitedBarrel4;
		public final LimitedBarrelConfig ironLimitedBarrel4;
		public final LimitedBarrelConfig goldLimitedBarrel4;
		public final LimitedBarrelConfig diamondLimitedBarrel4;
		public final LimitedBarrelConfig netheriteLimitedBarrel4;

		public final StorageConfig woodChest;
		public final StorageConfig copperChest;
		public final StorageConfig ironChest;
		public final StorageConfig goldChest;
		public final StorageConfig diamondChest;
		public final StorageConfig netheriteChest;

		public final TankConfig woodTank;
		public final TankConfig copperTank;
		public final TankConfig ironTank;
		public final TankConfig goldTank;
		public final TankConfig diamondTank;
		public final TankConfig netheriteTank;

		public final StorageConfig shulkerBox;
		public final StorageConfig copperShulkerBox;
		public final StorageConfig ironShulkerBox;
		public final StorageConfig goldShulkerBox;
		public final StorageConfig diamondShulkerBox;
		public final StorageConfig netheriteShulkerBox;
		public final ShulkerBoxDisallowedItems shulkerBoxDisallowedItems;

		public final StackUpgradeConfig stackUpgrade;
		public final CompactingUpgradeConfig compactingUpgrade;
		public final FilteredUpgradeConfig advancedCompactingUpgrade;
		public final FilteredUpgradeConfig feedingUpgrade;
		public final FilteredUpgradeConfig advancedFeedingUpgrade;
		public final FilteredUpgradeConfig filterUpgrade;
		public final FilteredUpgradeConfig advancedFilterUpgrade;
		public final MagnetUpgradeConfig magnetUpgrade;
		public final MagnetUpgradeConfig advancedMagnetUpgrade;
		public final FilteredUpgradeConfig pickupUpgrade;
		public final FilteredUpgradeConfig advancedPickupUpgrade;
		public final VoidUpgradeConfig voidUpgrade;
		public final VoidUpgradeConfig advancedVoidUpgrade;
		public final CookingUpgradeConfig smeltingUpgrade;
		public final CookingUpgradeConfig smokingUpgrade;
		public final CookingUpgradeConfig blastingUpgrade;
		public final AutoCookingUpgradeConfig autoSmeltingUpgrade;
		public final AutoCookingUpgradeConfig autoSmokingUpgrade;
		public final AutoCookingUpgradeConfig autoBlastingUpgrade;
		public final PumpUpgradeConfig pumpUpgrade;
		public final XpPumpUpgradeConfig xpPumpUpgrade;
		public final CompressionUpgradeConfig compressionUpgrade;
		public final HopperUpgradeConfig hopperUpgrade;
		public final HopperUpgradeConfig advancedHopperUpgrade;
		public final JukeboxUpgradeConfig advancedJukeboxUpgrade;
		public final AlchemyUpgradeConfig alchemyUpgrade;
		public final AlchemyUpgradeConfig advancedAlchemyUpgrade;

		public final ModConfigSpec.IntValue tooManyItemEntityDrops;
		public final MaxUgradesPerStorageConfig maxUpgradesPerStorage;
		public final ModConfigSpec.BooleanValue limitedBarrelCountDyeingEnabled;
		public final ModConfigSpec.IntValue controllerRange;
		public final ModConfigSpec.ConfigValue<List<? extends String>> genericWoodStorageModIds;
		public final ModConfigSpec.BooleanValue genericWoodStorageModIdsIsAllowList;

		public void initListeners(IEventBus modBus) {
			modBus.addListener(this::onConfigReload);
			modBus.addListener(this::onConfigLoad);
		}

		@SuppressWarnings("unused")
		// need the Event parameter for forge reflection to understand what event this listens to
		public void onConfigReload(ModConfigEvent.Reloading event) {
			clearCache();
		}

		@SuppressWarnings("unused")
		// need the Event parameter for forge reflection to understand what event this listens to
		public void onConfigLoad(ModConfigEvent.Loading event) {
			clearCache();
		}

		private void clearCache() {
			previewLayoutRevision++;
			stackUpgrade.clearNonStackableItems();
			compactingUpgrade.clearCache();
			maxUpgradesPerStorage.clearCache();
			compressionUpgrade.clearCache();
		}

		private volatile long previewLayoutRevision;

		public long getPreviewLayoutRevision() {
			return previewLayoutRevision;
		}

		private static <T> T getIfLoadedOrDefault(ModConfigSpec.ConfigValue<T> configValue) {
			return SERVER_SPEC.isLoaded() ? configValue.get() : configValue.getDefault();
		}

		public Server(ModConfigSpec.Builder builder) {
			genericWoodStorageModIds = builder.comment(
					"Mod IDs matched against the registry namespace of the resolved planks used for generic wood storage variants. Only affects automatically discovered generic woods.",
					"Disabled woods still work as crafting ingredients, but produce the recipe's default storage variant. Existing storages keep their wood appearance.")
					.worldRestart().defineListAllowEmpty("genericWoodStorageModIds", ArrayList::new, () -> "biomesoplenty",
							value -> value instanceof String modId && modId.matches("[a-z0-9_.-]+"));
			genericWoodStorageModIdsIsAllowList = builder.comment(
					"If true, only woods from listed mods get generic storage variants. If false, woods from listed mods are blocked and all other compatible woods are enabled.",
					"An empty allow list disables all generic wood variants; an empty block list enables all compatible generic woods.").worldRestart()
					.define("genericWoodStorageModIdsIsAllowList", false);

			woodBarrel = new StorageConfig(builder, "Wood Barrel", 27, 1);
			copperBarrel = new StorageConfig(builder, "Copper Barrel", 45, 1);
			ironBarrel = new StorageConfig(builder, "Iron Barrel", 54, 2);
			goldBarrel = new StorageConfig(builder, "Gold Barrel", 81, 3);
			diamondBarrel = new StorageConfig(builder, "Diamond Barrel", 108, 4);
			netheriteBarrel = new StorageConfig(builder, "Netherite Barrel", 132, 5);

			limitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Barrel I", 32, 1);
			copperLimitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Copper Barrel I", 53, 1);
			ironLimitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Iron Barrel I", 64, 2);
			goldLimitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Gold Barrel I", 96, 3);
			diamondLimitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Diamond Barrel I", 128, 4);
			netheriteLimitedBarrel1 = new LimitedBarrelConfig(builder, "Limited Netherite Barrel I", 160, 5);

			limitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Barrel II", 16, 1);
			copperLimitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Copper Barrel II", 27, 1);
			ironLimitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Iron Barrel II", 32, 2);
			goldLimitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Gold Barrel II", 48, 3);
			diamondLimitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Diamond Barrel II", 64, 4);
			netheriteLimitedBarrel2 = new LimitedBarrelConfig(builder, "Limited Netherite Barrel II", 80, 5);

			limitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Barrel III", 10, 1);
			copperLimitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Copper Barrel III", 17, 1);
			ironLimitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Iron Barrel III", 20, 2);
			goldLimitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Gold Barrel III", 30, 3);
			diamondLimitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Diamond Barrel III", 40, 4);
			netheriteLimitedBarrel3 = new LimitedBarrelConfig(builder, "Limited Netherite Barrel III", 50, 5);

			limitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Barrel IV", 8, 1);
			copperLimitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Copper Barrel IV", 13, 1);
			ironLimitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Iron Barrel IV", 16, 2);
			goldLimitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Gold Barrel IV", 24, 3);
			diamondLimitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Diamond Barrel IV", 32, 4);
			netheriteLimitedBarrel4 = new LimitedBarrelConfig(builder, "Limited Netherite Barrel IV", 40, 5);

			woodChest = new StorageConfig(builder, "Wood Chest", 27, 1);
			copperChest = new StorageConfig(builder, "Copper Chest", 45, 1);
			ironChest = new StorageConfig(builder, "Iron Chest", 54, 2);
			goldChest = new StorageConfig(builder, "Gold Chest", 81, 3);
			diamondChest = new StorageConfig(builder, "Diamond Chest", 108, 4);
			netheriteChest = new StorageConfig(builder, "Netherite Chest", 132, 5);

			woodTank = new TankConfig(builder, "Wood Tank", 8000, 1);
			copperTank = new TankConfig(builder, "Copper Tank", 12000, 1);
			ironTank = new TankConfig(builder, "Iron Tank", 16000, 2);
			goldTank = new TankConfig(builder, "Gold Tank", 32000, 3);
			diamondTank = new TankConfig(builder, "Diamond Tank", 64000, 4);
			netheriteTank = new TankConfig(builder, "Netherite Tank", 128000, 5);

			shulkerBox = new StorageConfig(builder, "Shulker Box", 27, 1);
			copperShulkerBox = new StorageConfig(builder, "Copper Shulker Box", 45, 1);
			ironShulkerBox = new StorageConfig(builder, "Iron Shulker Box", 54, 2);
			goldShulkerBox = new StorageConfig(builder, "Gold Shulker Box", 81, 3);
			diamondShulkerBox = new StorageConfig(builder, "Diamond Shulker Box", 108, 4);
			netheriteShulkerBox = new StorageConfig(builder, "Netherite Shulker Box", 132, 5);
			shulkerBoxDisallowedItems = new ShulkerBoxDisallowedItems(builder);

			stackUpgrade = new StackUpgradeConfig(builder);
			compactingUpgrade = new CompactingUpgradeConfig(builder, "Compacting Upgrade", "compactingUpgrade", 9, 3);
			advancedCompactingUpgrade = new FilteredUpgradeConfig(builder, "Advanced Compacting Upgrade", "advancedCompactingUpgrade", 16, 4);
			feedingUpgrade = new FilteredUpgradeConfig(builder, "Feeding Upgrade", "feedingUpgrade", 9, 3);
			advancedFeedingUpgrade = new FilteredUpgradeConfig(builder, "Advanced Feeding Upgrade", "advancedFeedingUpgrade", 16, 4);
			filterUpgrade = new FilteredUpgradeConfig(builder, "Filter Upgrade", "filterUpgrade", 9, 3);
			advancedFilterUpgrade = new FilteredUpgradeConfig(builder, "Advanced Filter Upgrade", "advancedFilterUpgrade", 16, 4);
			magnetUpgrade = new MagnetUpgradeConfig(builder, "Magnet Upgrade", "magnetUpgrade", 9, 3, 3);
			advancedMagnetUpgrade = new MagnetUpgradeConfig(builder, "Advanced Magnet Upgrade", "advancedMagnetUpgrade", 16, 4, 5);
			pickupUpgrade = new FilteredUpgradeConfig(builder, "Pickup Upgrade", "pickupUpgrade", 9, 3);
			advancedPickupUpgrade = new FilteredUpgradeConfig(builder, "Advanced Pickup Upgrade", "advancedPickupUpgrade", 16, 4);
			voidUpgrade = new VoidUpgradeConfig(builder, "Void Upgrade", "voidUpgrade", 9, 3);
			advancedVoidUpgrade = new VoidUpgradeConfig(builder, "Advanced Void Upgrade", "advancedVoidUpgrade", 16, 4);
			smeltingUpgrade = CookingUpgradeConfig.getInstance(builder, "Smelting Upgrade", "smeltingUpgrade");
			smokingUpgrade = CookingUpgradeConfig.getInstance(builder, "Smoking Upgrade", "smokingUpgrade");
			blastingUpgrade = CookingUpgradeConfig.getInstance(builder, "Blasting Upgrade", "blastingUpgrade");
			autoSmeltingUpgrade = new AutoCookingUpgradeConfig(builder, "Auto-Smelting Upgrade", "autoSmeltingUpgrade");
			autoSmokingUpgrade = new AutoCookingUpgradeConfig(builder, "Auto-Smoking Upgrade", "autoSmokingUpgrade");
			autoBlastingUpgrade = new AutoCookingUpgradeConfig(builder, "Auto-Blasting Upgrade", "autoBlastingUpgrade");
			pumpUpgrade = new PumpUpgradeConfig(builder);
			xpPumpUpgrade = new XpPumpUpgradeConfig(builder);
			compressionUpgrade = new CompressionUpgradeConfig(builder);
			hopperUpgrade = new HopperUpgradeConfig(builder, "Hopper Upgrade", "hopperUpgrade", 2, 2, 2, 2, 8, 1);
			advancedHopperUpgrade = new HopperUpgradeConfig(builder, "Advanced Hopper Upgrade", "advancedHopperUpgrade", 4, 4, 4, 4, 2, 4);
			advancedJukeboxUpgrade = new JukeboxUpgradeConfig(builder, "Advanced Jukebox Upgrade", "advancedJukeboxUpgrade", 12);
			alchemyUpgrade = new AlchemyUpgradeConfig(builder, "Alchemy Upgrade", "alchemyUpgrade", 4);
			advancedAlchemyUpgrade = new AlchemyUpgradeConfig(builder, "Advanced Alchemy Upgrade", "advancedAlchemyUpgrade", 8);

			maxUpgradesPerStorage = new MaxUgradesPerStorageConfig(builder, Map.of(ChestBlockEntity.STORAGE_TYPE,
					Map.of(StackUpgradeItem.UPGRADE_GROUP.name(), 2, ICookingUpgrade.UPGRADE_GROUP.name(), 1, JukeboxUpgradeItem.UPGRADE_GROUP.name(), 1),
					BarrelBlockEntity.STORAGE_TYPE,
					Map.of(StackUpgradeItem.UPGRADE_GROUP.name(), 2, ICookingUpgrade.UPGRADE_GROUP.name(), 1, JukeboxUpgradeItem.UPGRADE_GROUP.name(), 1),
					ShulkerBoxBlockEntity.STORAGE_TYPE,
					Map.of(StackUpgradeItem.UPGRADE_GROUP.name(), 2, ICookingUpgrade.UPGRADE_GROUP.name(), 1, JukeboxUpgradeItem.UPGRADE_GROUP.name(), 1),
					LimitedBarrelBlockEntity.STORAGE_TYPE, Map.of(ICookingUpgrade.UPGRADE_GROUP.name(), 1, JukeboxUpgradeItem.UPGRADE_GROUP.name(), 1)));

			tooManyItemEntityDrops = builder.comment(
					"Threshold of number of item entities dropped from chest / barrel above which break is canceled (unless shift key is pressed) and message is displayed explaining to player many drops and packing tape use")
					.defineInRange("tooManyItemEntityDrops", 200, 0, 1000);
			limitedBarrelCountDyeingEnabled = builder.comment("Determines if limited barrel counts can be dyed to change their color")
					.define("limitedBarrelCountDyeingEnabled", true);
			controllerRange = builder.comment("Defines the maximum range of the controller at which it connects storage blocks to multiblock")
					.defineInRange("controllerRange", 15, 4, 64);
		}

		public static class StorageConfig {
			public static final int MAX_INVENTORY_SLOTS = 180;
			public static final int MAX_UPGRADE_SLOTS = 10;
			public final ModConfigSpec.IntValue inventorySlotCount;
			public final ModConfigSpec.IntValue upgradeSlotCount;

			public StorageConfig(ModConfigSpec.Builder builder, String storagePrefix, int inventorySlotCountDefault, int upgradeSlotCountDefault) {
				builder.comment(storagePrefix + " Settings").translation(StorageTranslationHelper.INSTANCE.translConfig(toConfigKey(storagePrefix)))
						.push(storagePrefix.replace(" ", ""));
				inventorySlotCount = builder.comment("Number of inventory slots in the storage").defineInRange("inventorySlotCount", inventorySlotCountDefault,
						1, MAX_INVENTORY_SLOTS);
				upgradeSlotCount = builder.comment("Number of upgrade slots in the storage").defineInRange("upgradeSlotCount", upgradeSlotCountDefault, 0,
						MAX_UPGRADE_SLOTS);
				builder.pop();
			}

			public int numberOfInventorySlots() {
				return getIfLoadedOrDefault(inventorySlotCount);
			}

			public int numberOfUpgradeSlots() {
				return getIfLoadedOrDefault(upgradeSlotCount);
			}
		}

		public static class TankConfig {
			public final ModConfigSpec.IntValue capacity;
			public final ModConfigSpec.IntValue upgradeSlotCount;

			public TankConfig(ModConfigSpec.Builder builder, String storagePrefix, int capacityDefault, int upgradeSlotCountDefault) {
				builder.comment(storagePrefix + " Settings").translation(StorageTranslationHelper.INSTANCE.translConfig(toConfigKey(storagePrefix)))
						.push(storagePrefix.replace(" ", ""));
				capacity = builder.comment("Fluid capacity in mB per tank block; tank height and stack upgrades multiply this capacity")
						.defineInRange("capacity", capacityDefault, 1, Integer.MAX_VALUE);
				upgradeSlotCount = builder.comment("Number of upgrade slots in the tank").defineInRange("upgradeSlotCount", upgradeSlotCountDefault, 0, 10);
				builder.pop();
			}
		}

		public static class LimitedBarrelConfig {
			public static final int MAX_BASE_SLOT_LIMIT_MULTIPLIER = 8192;
			public static final int MAX_UPGRADE_SLOTS = 10;
			public final ModConfigSpec.IntValue baseSlotLimitMultiplier;
			public final ModConfigSpec.IntValue upgradeSlotCount;

			public LimitedBarrelConfig(ModConfigSpec.Builder builder, String storagePrefix, int baseSlotLimitMultiplierDefault, int upgradeSlotCountDefault) {
				builder.comment(storagePrefix + " Settings").translation(StorageTranslationHelper.INSTANCE.translConfig(toConfigKey(storagePrefix)))
						.push(storagePrefix.replace(" ", ""));
				baseSlotLimitMultiplier = builder.comment("Multiplier that's used to calculate base slot limit").defineInRange("baseSlotLimitMultiplier",
						baseSlotLimitMultiplierDefault, 1, MAX_BASE_SLOT_LIMIT_MULTIPLIER);
				upgradeSlotCount = builder.comment("Number of upgrade slots in the storage").defineInRange("upgradeSlotCount", upgradeSlotCountDefault, 0,
						MAX_UPGRADE_SLOTS);
				builder.pop();
			}

			public int baseSlotLimitMultiplier() {
				return getIfLoadedOrDefault(baseSlotLimitMultiplier);
			}

			public int upgradeSlotCount() {
				return getIfLoadedOrDefault(upgradeSlotCount);
			}
		}

		private static String toConfigKey(String storagePrefix) {
			String[] parts = storagePrefix.split(" ");
			StringBuilder key = new StringBuilder();
			for (int i = 0; i < parts.length; i++) {
				String part = switch (parts[i]) {
					case "IV" -> "4";
					case "III" -> "3";
					case "II" -> "2";
					case "I" -> "1";
					default -> parts[i];
				};

				if (i == 0) {
					key.append(part, 0, 1).append(part.substring(1));
					key.setCharAt(0, Character.toLowerCase(key.charAt(0)));
				} else if (Character.isDigit(part.charAt(0))) {
					key.append(part);
				} else {
					key.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
				}
			}
			return key.toString();
		}

		public static class ShulkerBoxDisallowedItems {
			private final ModConfigSpec.BooleanValue containerItemsDisallowed;
			private final ModConfigSpec.ConfigValue<List<? extends String>> disallowedItemsList;
			private boolean initialized = false;
			private Set<Item> disallowedItemsSet = null;

			ShulkerBoxDisallowedItems(ModConfigSpec.Builder builder) {
				builder.push("shulkerBoxDisallowedItems");
				disallowedItemsList = builder.comment("List of items that are not allowed to be put in shulker boxes - e.g. \"minecraft:bundle\"")
						.defineListAllowEmpty("disallowedItems", ArrayList::new, () -> "minecraft:bundle",
								mapping -> mapping instanceof String str && str.matches(REGISTRY_NAME_MATCHER));
				containerItemsDisallowed = builder
						.comment("Determines if container items (those that override canFitInsideContainerItems to false) are able to fit in shulker boxes")
						.define("containerItemsDisallowed", false);
				builder.pop();
			}

			public boolean isItemDisallowed(Item item) {
				if (!SERVER_SPEC.isLoaded()) {
					return true;
				}

				if (!initialized) {
					loadDisallowedSet();
				}

				if (Boolean.TRUE.equals(containerItemsDisallowed.get()) && !item.canFitInsideContainerItems()) {
					return true;
				}

				return disallowedItemsSet.contains(item);
			}

			private void loadDisallowedSet() {
				initialized = true;
				disallowedItemsSet = new HashSet<>();

				for (String disallowedItemName : disallowedItemsList.get()) {
					Identifier registryName = Identifier.parse(disallowedItemName);
					BuiltInRegistries.ITEM.getOptional(registryName).ifPresent(disallowedItemsSet::add);
				}
			}
		}

		public static class MaxUgradesPerStorageConfig implements IUpgradeCountLimitConfig {
			private final ModConfigSpec.ConfigValue<List<? extends String>> maxUpgradesPerStorageList;
			@Nullable
			private Map<String, Map<String, Integer>> maxUpgradesPerStorage = null;

			protected MaxUgradesPerStorageConfig(ModConfigSpec.Builder builder, Map<String, Map<String, Integer>> defaultUpgradesPerStorage) {
				maxUpgradesPerStorageList = builder.comment(
						"Limit of maximum number of upgrades of type per storage in format of \"StorageType|UpgradeRegistryName[or UpgradeGroup]|MaxNumber\"")
						.defineList("maxUpgradesPerStorage", convertToList(defaultUpgradesPerStorage), () -> "upgrade_name|1",
								mapping -> ((String) mapping).matches(MAX_UPGRADES_MATCHER));
			}

			private List<String> convertToList(Map<String, Map<String, Integer>> defaultUpgradesPerStorage) {
				List<String> list = new ArrayList<>();
				defaultUpgradesPerStorage.forEach((storageType, upgradeMap) -> upgradeMap
						.forEach((upgradeName, maxNumber) -> list.add(storageType + "|" + upgradeName + "|" + maxNumber)));
				return list;
			}

			public void clearCache() {
				maxUpgradesPerStorage = null;
			}

			@Override
			public int getMaxUpgradesPerStorage(String storageType, @Nullable Identifier upgradeRegistryName) {
				if (maxUpgradesPerStorage == null) {
					initMaxUpgradesPerStorage();
				}
				if (upgradeRegistryName == null) {
					return Integer.MAX_VALUE;
				}

				if (!maxUpgradesPerStorage.containsKey(storageType)) {
					return Integer.MAX_VALUE;
				}

				return maxUpgradesPerStorage.get(storageType).getOrDefault(upgradeRegistryName.getPath(), Integer.MAX_VALUE);
			}

			private void initMaxUpgradesPerStorage() {
				maxUpgradesPerStorage = new HashMap<>();
				for (String entry : maxUpgradesPerStorageList.get()) {
					String[] parts = entry.split("\\|");
					if (parts.length != 3) {
						continue;
					}

					String storageType = parts[0];
					String upgradeName = parts[1];
					int maxNumber = Integer.parseInt(parts[2]);

					maxUpgradesPerStorage.computeIfAbsent(storageType, k -> new HashMap<>()).put(upgradeName, maxNumber);
				}
			}

			@Override
			public int getMaxUpgradesInGroupPerStorage(String storageType, UpgradeGroup upgradeGroup) {
				if (maxUpgradesPerStorage == null) {
					initMaxUpgradesPerStorage();
				}
				if (!maxUpgradesPerStorage.containsKey(storageType)) {
					return Integer.MAX_VALUE;
				}

				return maxUpgradesPerStorage.get(storageType).getOrDefault(upgradeGroup.name(), Integer.MAX_VALUE);
			}
		}
	}
}
