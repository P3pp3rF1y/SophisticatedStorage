package net.p3pp3rf1y.sophisticatedstorage.util;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.WoodStorageBlockBase;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiPredicate;

public class GenericWoodStorageHelper {
	private static final List<WoodType> VANILLA_WOOD_TYPES = List.of(WoodType.OAK, WoodType.SPRUCE, WoodType.BIRCH, WoodType.ACACIA, WoodType.CHERRY,
			WoodType.JUNGLE, WoodType.DARK_OAK, WoodType.PALE_OAK, WoodType.POPLAR, WoodType.CRIMSON, WoodType.WARPED, WoodType.MANGROVE, WoodType.BAMBOO);
	private static final Object CACHE_LOCK = new Object();
	@Nullable
	private static volatile KnownWoodTypes knownWoodTypes;
	@Nullable
	private static volatile CacheState cacheState = null;

	private GenericWoodStorageHelper() {
	}

	public static Collection<WoodType> getKnownWoodTypes() {
		return getKnownWoodTypesByName().values();
	}

	private static Map<String, WoodType> getKnownWoodTypesByName() {
		int registeredBlockCount = BuiltInRegistries.BLOCK.keySet().size();
		KnownWoodTypes cached = knownWoodTypes;
		if (cached != null && cached.registeredBlockCount() == registeredBlockCount) {
			return cached.types();
		}
		Map<String, WoodType> woodTypes = new LinkedHashMap<>();
		VANILLA_WOOD_TYPES.forEach(type -> woodTypes.put(type.name(), type));
		// WoodType has no registry. Registered signs expose additional modded types. Signless types cannot be enumerated here.
		// Stored wood names remain intact even when their type is not discoverable.
		for (Block block : BuiltInRegistries.BLOCK) {
			if (block instanceof SignBlock sign) {
				WoodType type = sign.type();
				woodTypes.putIfAbsent(type.name(), type);
			}
		}
		Map<String, WoodType> types = Collections.unmodifiableMap(woodTypes);
		knownWoodTypes = new KnownWoodTypes(registeredBlockCount, types);
		return types;
	}

	@Nullable
	public static WoodType getWoodTypeByName(String name) {
		return getKnownWoodTypesByName().get(name);
	}

	private record KnownWoodTypes(int registeredBlockCount, Map<String, WoodType> types) {
	}

	public static boolean isCustomTexturedWood(WoodType woodType) {
		return WoodStorageBlockBase.CUSTOM_TEXTURE_WOOD_TYPES.containsKey(woodType);
	}

	public static boolean isGenericWood(WoodType woodType) {
		return getGenericWoodInfo(woodType).isPresent();
	}

	public static Optional<GenericWoodInfo> getGenericWoodInfo(WoodType woodType) {
		return Optional.ofNullable(getCacheState().genericWoods().get(woodType));
	}

	public static Collection<WoodType> getGenericWoodTypes() {
		return getCacheState().genericWoods().keySet();
	}

	public static boolean isGenericWoodEnabled(WoodType woodType) {
		return getGenericWoodInfo(woodType).map(info -> Config.isGenericWoodStorageModEnabled(info.planksLocation().getNamespace())).orElse(false);
	}

	public static Collection<WoodType> getEnabledGenericWoodTypes() {
		return getGenericWoodTypes().stream().filter(GenericWoodStorageHelper::isGenericWoodEnabled).toList();
	}

	public static void invalidateCache() {
		synchronized (CACHE_LOCK) {
			cacheState = null;
		}
	}

	public static Optional<WoodType> getWoodTypeForPlanks(ItemStack stack) {
		return Optional.ofNullable(getCacheState().plankItems().get(stack.getItem()));
	}

	public static Optional<WoodType> getWoodTypeForSlab(ItemStack stack) {
		return Optional.ofNullable(getCacheState().slabItems().get(stack.getItem()));
	}

	public static Component getWoodDisplayName(WoodType woodType) {
		WoodName woodName = getDisplayWoodName(woodType);
		return Component.translatableWithFallback("wood_name.sophisticatedstorage." + woodName.translationKeyName(),
				getFallbackWoodDisplayName(woodName.path()));
	}

	private static WoodName getDisplayWoodName(WoodType woodType) {
		String woodTypeName = woodType.name().toLowerCase(Locale.ROOT);
		return getGenericWoodInfo(woodType).map(info -> {
			Identifier planksLocation = BuiltInRegistries.BLOCK.getKey(info.planks());
			String planksBasePath = removeSuffix(planksLocation.getPath(), "_planks");
			return woodTypeName.equals(planksLocation.getNamespace() + "_" + planksBasePath)
					? new WoodName(planksLocation.getNamespace(), planksBasePath, planksLocation.getNamespace() + "." + planksBasePath)
					: getWoodName(woodType);
		}).orElseGet(() -> getWoodName(woodType));
	}

	private static String getFallbackWoodDisplayName(String woodName) {
		String[] parts = woodName.split("_");
		StringBuilder displayName = new StringBuilder();
		for (String part : parts) {
			if (part.isEmpty()) {
				continue;
			}
			if (!displayName.isEmpty()) {
				displayName.append(' ');
			}
			displayName.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return displayName.toString();
	}

	private static CacheState getCacheState() {
		int woodTypeCount = getKnownWoodTypes().size();
		boolean itemTagsAvailable = areItemTagsAvailable();
		CacheState currentCacheState = cacheState;
		if (currentCacheState != null && currentCacheState.matches(woodTypeCount, itemTagsAvailable)) {
			return currentCacheState;
		}

		synchronized (CACHE_LOCK) {
			Collection<WoodType> woodTypes = getKnownWoodTypes();
			woodTypeCount = woodTypes.size();
			itemTagsAvailable = areItemTagsAvailable();
			currentCacheState = cacheState;
			if (currentCacheState != null && currentCacheState.matches(woodTypeCount, itemTagsAvailable)) {
				return currentCacheState;
			}

			Map<WoodType, GenericWoodInfo> discoveredWoods = new LinkedHashMap<>();
			Map<Item, WoodType> discoveredPlankItems = new HashMap<>();
			Map<Item, WoodType> discoveredSlabItems = new HashMap<>();
			WoodItemCandidates candidates = getBlockItemCandidates();

			woodTypes.stream().filter(woodType -> !isCustomTexturedWood(woodType))
					.forEach(woodType -> findGenericWoodInfo(woodType, candidates.planks(), candidates.slabs()).ifPresent(info -> {
						discoveredWoods.put(woodType, info);
						discoveredPlankItems.put(info.planks().asItem(), woodType);
						discoveredSlabItems.put(info.slab().asItem(), woodType);
					}));

			currentCacheState = new CacheState(Map.copyOf(discoveredWoods), Map.copyOf(discoveredPlankItems), Map.copyOf(discoveredSlabItems), woodTypeCount,
					itemTagsAvailable);
			cacheState = currentCacheState;
			return currentCacheState;
		}
	}

	private static boolean areItemTagsAvailable() {
		return Items.OAK_PLANKS.getDefaultInstance().is(ItemTags.PLANKS);
	}

	private static Optional<GenericWoodInfo> findGenericWoodInfo(WoodType woodType, List<WoodItemCandidate> plankCandidates,
			List<WoodItemCandidate> slabCandidates) {
		String woodTypeName = woodType.name().toLowerCase(Locale.ROOT);
		List<WoodItemCandidate> matchingPlankCandidates = plankCandidates.stream().filter(candidate -> candidate.matches(woodTypeName)).toList();
		if (matchingPlankCandidates.isEmpty()) {
			return Optional.empty();
		}

		List<WoodItemCandidate> matchingSlabCandidates = slabCandidates.stream().filter(candidate -> candidate.matches(woodTypeName)).toList();
		if (matchingSlabCandidates.isEmpty()) {
			return Optional.empty();
		}

		Optional<WoodItemCandidate> planks = getUnambiguousCandidate(matchingPlankCandidates, matchingSlabCandidates);
		if (planks.isEmpty()) {
			return Optional.empty();
		}

		WoodItemCandidate plankItem = planks.get();
		Optional<Block> slab = matchingSlabCandidates.stream().filter(slabCandidate -> slabCandidate.matches(plankItem.namespace(), plankItem.basePath()))
				.findFirst().map(WoodItemCandidate::blockItem).map(BlockItem::getBlock);
		return slab.map(block -> new GenericWoodInfo(woodType, plankItem.getBlock(), block));
	}

	private static Optional<WoodItemCandidate> getUnambiguousCandidate(List<WoodItemCandidate> plankCandidates, List<WoodItemCandidate> slabCandidates) {
		if (plankCandidates.size() == 1) {
			return Optional.of(plankCandidates.get(0));
		}

		List<WoodItemCandidate> matchingNamespacePlanks = plankCandidates.stream()
				.filter(planks -> slabCandidates.stream().anyMatch(slab -> slab.matches(planks.namespace(), planks.basePath()))).toList();
		return matchingNamespacePlanks.size() == 1 ? Optional.of(matchingNamespacePlanks.get(0)) : Optional.empty();
	}

	private static WoodName getWoodName(WoodType woodType) {
		String name = woodType.name().toLowerCase(Locale.ROOT);
		Identifier location = Identifier.tryParse(name);
		if (name.contains(":") && location != null) {
			return new WoodName(location.getNamespace(), location.getPath(), location.getNamespace() + "." + location.getPath());
		}

		return new WoodName(null, name, name);
	}

	private static WoodItemCandidates getBlockItemCandidates() {
		return getBlockItemCandidates(BuiltInRegistries.ITEM.entrySet(), (item, tag) -> new ItemStack(item).is(tag));
	}

	static WoodItemCandidates getBlockItemCandidates(Iterable<Map.Entry<ResourceKey<Item>, Item>> itemEntries, BiPredicate<Item, TagKey<Item>> isInTag) {
		List<WoodItemCandidate> planks = new ArrayList<>();
		List<WoodItemCandidate> slabs = new ArrayList<>();
		for (Map.Entry<ResourceKey<Item>, Item> entry : itemEntries) {
			Item item = entry.getValue();
			Identifier location = entry.getKey().identifier();
			String path = location.getPath();
			if (path.endsWith("_planks") && isInTag.test(item, ItemTags.PLANKS) && item instanceof BlockItem) {
				planks.add(new WoodItemCandidate(item, location, "_planks"));
			} else if (path.endsWith("_slab") && isInTag.test(item, ItemTags.WOODEN_SLABS) && item instanceof BlockItem) {
				slabs.add(new WoodItemCandidate(item, location, "_slab"));
			}
		}
		return new WoodItemCandidates(planks, slabs);
	}

	private static String removeSuffix(String value, String suffix) {
		return value.endsWith(suffix) ? value.substring(0, value.length() - suffix.length()) : value;
	}

	private record WoodName(@Nullable String namespace, String path, String translationKeyName) {
	}

	static record WoodItemCandidates(List<WoodItemCandidate> planks, List<WoodItemCandidate> slabs) {
	}

	static record WoodItemCandidate(Item item, Identifier location, String suffix) {

		private BlockItem blockItem() {
			return (BlockItem) item;
		}

		private Block getBlock() {
			return blockItem().getBlock();
		}

		private String namespace() {
			return location.getNamespace();
		}

		private String basePath() {
			return removeSuffix(location.getPath(), suffix);
		}

		boolean matches(String woodTypeName) {
			String basePath = basePath();
			String namespace = namespace();
			return woodTypeName.equals(basePath) || woodTypeName.equals(namespace + ":" + basePath) || woodTypeName.equals(namespace + "_" + basePath);
		}

		private boolean matches(String namespace, String basePath) {
			return namespace().equals(namespace) && basePath().equals(basePath);
		}
	}

	private record CacheState(Map<WoodType, GenericWoodInfo> genericWoods, Map<Item, WoodType> plankItems, Map<Item, WoodType> slabItems, int woodTypeCount,
			boolean itemTagsAvailable) {
		private boolean matches(int currentWoodTypeCount, boolean currentItemTagsAvailable) {
			return woodTypeCount == currentWoodTypeCount && itemTagsAvailable == currentItemTagsAvailable;
		}
	}

	public record GenericWoodInfo(WoodType woodType, Block planks, Block slab) {
		public Identifier planksLocation() {
			return BuiltInRegistries.BLOCK.getKey(planks);
		}
	}
}
