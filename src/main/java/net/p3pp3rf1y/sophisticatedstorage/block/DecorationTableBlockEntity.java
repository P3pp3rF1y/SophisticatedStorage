package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.FastColor;
import net.minecraft.world.Clearable;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedcore.util.InventoryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.item.BarrelBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.PaintbrushItem;
import net.p3pp3rf1y.sophisticatedstorage.item.SimpleMaterialBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.util.DecorationHelper;

import javax.annotation.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class DecorationTableBlockEntity extends BlockEntity implements Clearable {
	public enum MaterialLayout {
		NONE, SINGLE, BARREL
	}

	public static final int TOP_INNER_TRIM_SLOT = 0;
	public static final int TOP_TRIM_SLOT = 1;
	public static final int SIDE_TRIM_SLOT = 2;
	public static final int BOTTOM_TRIM_SLOT = 3;
	public static final int TOP_CORE_SLOT = 4;
	public static final int SIDE_CORE_SLOT = 5;
	public static final int BOTTOM_CORE_SLOT = 6;
	public static final int RED_DYE_SLOT = 0;
	public static final int GREEN_DYE_SLOT = 1;
	public static final int BLUE_DYE_SLOT = 2;
	public static final Set<Item> STORAGES_WIHOUT_TOP_INNER_TRIM = Set.of(ModBlocks.BARREL_ITEM.get(), ModBlocks.COPPER_BARREL_ITEM.get(),
			ModBlocks.IRON_BARREL_ITEM.get(), ModBlocks.GOLD_BARREL_ITEM.get(), ModBlocks.DIAMOND_BARREL_ITEM.get(), ModBlocks.NETHERITE_BARREL_ITEM.get(),
			ModBlocks.LIMITED_BARREL_1_ITEM.get(), ModBlocks.LIMITED_COPPER_BARREL_1_ITEM.get(), ModBlocks.LIMITED_IRON_BARREL_1_ITEM.get(),
			ModBlocks.LIMITED_GOLD_BARREL_1_ITEM.get(), ModBlocks.LIMITED_DIAMOND_BARREL_1_ITEM.get(), ModBlocks.LIMITED_NETHERITE_BARREL_1_ITEM.get());

	private static final Map<Predicate<ItemStack>, IItemDecorator> ITEM_DECORATORS = new LinkedHashMap<>();

	public static void registerItemDecorator(Predicate<ItemStack> itemMatcher, IItemDecorator itemDecorator) {
		ITEM_DECORATORS.put(itemMatcher, itemDecorator);
	}

	private final Map<ResourceLocation, Integer> remainingParts = new HashMap<>();

	private final ItemStackHandler decorativeBlocks = new ItemStackHandler(7) {
		@Override
		protected void onContentsChanged(int slot) {
			super.onContentsChanged(slot);
			updateResultAndSetChanged();
		}

		@Override
		public boolean isItemValid(int slot, ItemStack stack) {
			return isMaterialSlotActive(slot) && isValidDecorativeBlock(stack);
		}
	};

	private final ItemStackHandler dyes = new ItemStackHandler(3) {
		@Override
		protected void onContentsChanged(int slot) {
			super.onContentsChanged(slot);
			updateResultAndSetChanged();
		}

		@Override
		public boolean isItemValid(int slot, ItemStack stack) {
			if (!areTintsActive()) {
				return false;
			}
			return switch (slot) {
				case RED_DYE_SLOT -> stack.is(Tags.Items.DYES_RED);
				case GREEN_DYE_SLOT -> stack.is(Tags.Items.DYES_GREEN);
				case BLUE_DYE_SLOT -> stack.is(Tags.Items.DYES_BLUE);
				default -> false;
			};
		}
	};

	private ItemStack result = ItemStack.EMPTY;

	private final Map<Integer, Boolean> slotMaterialInheritance = new HashMap<>();
	private int accentColor = -1;
	private int mainColor = -1;

	private final Set<ResourceLocation> missingDyes = new HashSet<>();

	public void updateResultAndSetChanged() {
		updateResult();
		setChanged();
	}

	private final ItemStackHandler storageBlock = new ItemStackHandler(1) {
		@Override
		protected void onContentsChanged(int slot) {
			super.onContentsChanged(slot);
			updateResultAndSetChanged();
		}

		@Override
		public boolean isItemValid(int slot, ItemStack stack) {
			return ITEM_DECORATORS.keySet().stream().anyMatch(predicate -> predicate.test(stack));
		}
	};

	private void updateResult() {
		missingDyes.clear();
		result = ItemStack.EMPTY;

		ItemStack input = storageBlock.getStackInSlot(0);
		if (input.isEmpty()) {
			return;
		}

		getItemDecorator(input).ifPresent(itemDecorator -> {
			TintDecorationResult decorationResult = decorateItem(itemDecorator, input);
			result = decorationResult.result();
			missingDyes.addAll(calculateMissingDyes(decorationResult.requiredDyeParts()));
		});
	}

	private static Optional<IItemDecorator> getItemDecorator(ItemStack input) {
		return ITEM_DECORATORS.entrySet().stream().filter(e -> e.getKey().test(input)).findFirst().map(Map.Entry::getValue);
	}

	private TintDecorationResult decorateItem(IItemDecorator itemDecorator, ItemStack input) {
		MaterialLayout materialLayout = itemDecorator.getMaterialLayout(input);
		if (materialLayout == MaterialLayout.BARREL) {
			Map<BarrelMaterial, ResourceLocation> materialsToApply = getMaterialsToApply(itemDecorator.supportsTopInnerTrim(input));
			if (!materialsToApply.isEmpty()) {
				return new TintDecorationResult(itemDecorator.decorateWithMaterials(input, materialsToApply), Collections.emptyMap());
			}
		} else if (materialLayout == MaterialLayout.SINGLE) {
			Optional<ResourceLocation> materialToApply = getSingleMaterialToApply();
			if (materialToApply.isPresent()) {
				return new TintDecorationResult(itemDecorator.decorateWithSimpleMaterial(input, materialToApply.get()), Collections.emptyMap());
			}
		}
		if (supportsAnyTint(itemDecorator, input)) {
			return decorateWithTints(itemDecorator, input);
		}
		return TintDecorationResult.EMPTY;
	}

	private TintDecorationResult decorateWithTints(IItemDecorator itemDecorator, ItemStack input) {
		return itemDecorator.decorateWithTints(input, getMainColorToApply(itemDecorator, input), getAccentColorToApply(itemDecorator, input));
	}

	private int getMainColorToApply(IItemDecorator itemDecorator, ItemStack input) {
		return itemDecorator.supportsMainTint(input) ? mainColor : -1;
	}

	private int getAccentColorToApply(IItemDecorator itemDecorator, ItemStack input) {
		return itemDecorator.supportsAccentTint(input) ? accentColor : -1;
	}

	private static boolean supportsAnyTint(IItemDecorator itemDecorator, ItemStack input) {
		return itemDecorator.supportsMainTint(input) || itemDecorator.supportsAccentTint(input);
	}

	public boolean hasMaterials() {
		for (int slot = 0; slot < decorativeBlocks.getSlots(); slot++) {
			if (isMaterialSlotActive(slot) && !decorativeBlocks.getStackInSlot(slot).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	public MaterialLayout getMaterialLayout() {
		ItemStack input = storageBlock.getStackInSlot(0);
		return getItemDecorator(input).map(itemDecorator -> itemDecorator.getMaterialLayout(input)).orElse(MaterialLayout.NONE);
	}

	public boolean isMaterialSlotActive(int slot) {
		return switch (getMaterialLayout()) {
			case SINGLE -> slot == TOP_INNER_TRIM_SLOT;
			case BARREL -> slot >= TOP_INNER_TRIM_SLOT && slot <= BOTTOM_CORE_SLOT;
			case NONE -> false;
		};
	}

	public boolean areTintsActive() {
		ItemStack input = storageBlock.getStackInSlot(0);
		return getItemDecorator(input).map(itemDecorator -> supportsAnyTint(itemDecorator, input)).orElse(false);
	}

	public boolean isMainTintActive() {
		ItemStack input = storageBlock.getStackInSlot(0);
		return getItemDecorator(input).map(itemDecorator -> itemDecorator.supportsMainTint(input)).orElse(false);
	}

	public boolean isAccentTintActive() {
		ItemStack input = storageBlock.getStackInSlot(0);
		return getItemDecorator(input).map(itemDecorator -> itemDecorator.supportsAccentTint(input)).orElse(false);
	}

	public List<ItemStack> getDecoratedPreviewStacks() {
		ItemStack input = storageBlock.getStackInSlot(0);
		return getItemDecorator(input).map(itemDecorator -> {
			List<ItemStack> previewStacks = new ArrayList<>();
			itemDecorator.getPreviewStackInputs(input, hasMaterials()).forEach(stack -> {
				getItemDecorator(stack).ifPresent(inputItemDecorator -> {
					TintDecorationResult decorationResult = decorateItem(inputItemDecorator, stack);
					if (!decorationResult.result().isEmpty()) {
						previewStacks.addAll(itemDecorator.getPreviewVariants(decorationResult.result()));
					}
				});
			});
			return previewStacks;
		}).orElse(Collections.emptyList());
	}

	public static boolean allMaterialsMatch(Map<BarrelMaterial, ResourceLocation> newMaterials, Map<BarrelMaterial, ResourceLocation> currentMaterials) {
		if (newMaterials.size() != currentMaterials.size()) {
			return false;
		}

		for (Map.Entry<BarrelMaterial, ResourceLocation> entry : newMaterials.entrySet()) {
			if (!entry.getValue().equals(currentMaterials.get(entry.getKey()))) {
				return false;
			}
		}

		return true;
	}

	private Set<ResourceLocation> calculateMissingDyes(Map<TagKey<Item>, Integer> requiredDyeParts) {
		Set<ResourceLocation> missingDyes = new HashSet<>();
		if (!dyes.getStackInSlot(RED_DYE_SLOT).isEmpty() && !dyes.getStackInSlot(GREEN_DYE_SLOT).isEmpty() && !dyes.getStackInSlot(BLUE_DYE_SLOT).isEmpty()) {
			return missingDyes;
		}

		Map<ResourceLocation, Integer> partsNeeded = requiredDyeParts.entrySet().stream().map(entry -> Map.entry(entry.getKey().location(), entry.getValue()))
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

		for (Map.Entry<ResourceLocation, Integer> entry : partsNeeded.entrySet()) {
			if (entry.getKey().equals(Tags.Items.DYES_RED.location()) && dyes.getStackInSlot(RED_DYE_SLOT).isEmpty()) {
				missingDyes.add(entry.getKey());
			} else if (entry.getKey().equals(Tags.Items.DYES_GREEN.location()) && dyes.getStackInSlot(GREEN_DYE_SLOT).isEmpty()) {
				missingDyes.add(entry.getKey());
			} else if (entry.getKey().equals(Tags.Items.DYES_BLUE.location()) && dyes.getStackInSlot(BLUE_DYE_SLOT).isEmpty()) {
				missingDyes.add(entry.getKey());
			}
		}
		return missingDyes;
	}

	private static Map<TagKey<Item>, Integer> calculateRequiredDyes(int mainColorToSet, int accentColorToSet, int currentMainColor, int currentAccentColor) {
		return DecorationHelper.getDyePartsNeeded(mainColorToSet, accentColorToSet, currentMainColor, currentAccentColor);
	}

	public Set<ResourceLocation> getMissingDyes() {
		return missingDyes;
	}

	private void setMaterialsFromDecorativeBlocks(Map<BarrelMaterial, ResourceLocation> materials, boolean supportsInnerTrim) {
		ResourceLocation topInnerTrimMaterialLocation = setMaterialFromBlock(TOP_INNER_TRIM_SLOT, null, materials, BarrelMaterial.TOP_INNER_TRIM,
				supportsInnerTrim);
		ResourceLocation topTrimMaterialLocation = setMaterialFromBlock(TOP_TRIM_SLOT, topInnerTrimMaterialLocation, materials, BarrelMaterial.TOP_TRIM, true);
		ResourceLocation sideTrimMaterialLocation = setMaterialFromBlock(SIDE_TRIM_SLOT, topTrimMaterialLocation, materials, BarrelMaterial.SIDE_TRIM, true);
		setMaterialFromBlock(BOTTOM_TRIM_SLOT, sideTrimMaterialLocation, materials, BarrelMaterial.BOTTOM_TRIM, true);
		ResourceLocation topMaterialLocation = setMaterialFromBlock(TOP_CORE_SLOT, topTrimMaterialLocation, materials, BarrelMaterial.TOP, true);
		ResourceLocation sideMaterialLocation = setMaterialFromBlock(SIDE_CORE_SLOT, topMaterialLocation, materials, BarrelMaterial.SIDE, true);
		setMaterialFromBlock(BOTTOM_CORE_SLOT, sideMaterialLocation, materials, BarrelMaterial.BOTTOM, true);
	}

	@Nullable
	private ResourceLocation setMaterialFromBlock(int slotIndex, @Nullable ResourceLocation defaultMaterialLocation,
			Map<BarrelMaterial, ResourceLocation> materials, BarrelMaterial material, boolean addToMaterials) {
		ItemStack decorativeBlock = decorativeBlocks.getStackInSlot(slotIndex);
		ResourceLocation materialLocation = DecorationHelper.getMaterialLocation(decorativeBlock)
				.orElse(isSlotMaterialInherited(slotIndex) ? defaultMaterialLocation : null);
		if (materialLocation != null) {
			if (addToMaterials) {
				materials.put(material, materialLocation);
			}
			return materialLocation;
		}
		return null;
	}

	public DecorationTableBlockEntity(BlockPos pos, BlockState blockState) {
		super(ModBlocks.DECORATION_TABLE_BLOCK_ENTITY_TYPE.get(), pos, blockState);
	}

	public ItemStackHandler getDecorativeBlocks() {
		return decorativeBlocks;
	}

	public ItemStackHandler getDyes() {
		return dyes;
	}

	public ItemStackHandler getStorageBlock() {
		return storageBlock;
	}

	public ItemStack getResult() {
		return result;
	}

	public ItemStack extractResult(int count) {
		ItemStack result = getResult();
		if (result.isEmpty()) {
			return ItemStack.EMPTY;
		}
		ItemStack extracted = result.copy();
		extracted.setCount(count);
		if (count >= result.getCount()) {
			this.result = ItemStack.EMPTY;
		} else {
			result.shrink(count);
		}
		setChanged();
		return extracted;
	}

	public boolean isSlotMaterialInherited(int slot) {
		if (getMaterialLayout() != MaterialLayout.BARREL || !isMaterialSlotActive(slot)) {
			return false;
		}
		return slotMaterialInheritance.getOrDefault(slot, true);
	}

	public ItemStack getInheritedItem(int childSlot) {
		if (getMaterialLayout() != MaterialLayout.BARREL || !isMaterialSlotActive(childSlot)) {
			return ItemStack.EMPTY;
		}
		while (isSlotMaterialInherited(childSlot)) {
			int parentSlot = getSlotInheritedFrom(childSlot);
			if (parentSlot == -1) {
				return ItemStack.EMPTY;
			} else if (!decorativeBlocks.getStackInSlot(parentSlot).isEmpty()) {
				return decorativeBlocks.getStackInSlot(parentSlot);
			}
			childSlot = parentSlot;
		}
		return ItemStack.EMPTY;
	}

	public int getSlotInheritedFrom(int slot) {
		return switch (slot) {
			case TOP_TRIM_SLOT -> TOP_INNER_TRIM_SLOT;
			case SIDE_TRIM_SLOT -> TOP_TRIM_SLOT;
			case BOTTOM_TRIM_SLOT -> SIDE_TRIM_SLOT;
			case TOP_CORE_SLOT -> TOP_TRIM_SLOT;
			case SIDE_CORE_SLOT -> TOP_CORE_SLOT;
			case BOTTOM_CORE_SLOT -> SIDE_CORE_SLOT;
			default -> -1;
		};
	}

	public void setSlotMaterialInheritance(int slot, boolean value) {
		if (getMaterialLayout() != MaterialLayout.BARREL || !isMaterialSlotActive(slot)) {
			return;
		}
		if (value) {
			slotMaterialInheritance.remove(slot);
		} else {
			slotMaterialInheritance.put(slot, false);
		}
		updateResultAndSetChanged();
	}

	@Nullable
	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = super.getUpdateTag(registries);
		saveData(tag, registries);
		return tag;
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		decorativeBlocks.deserializeNBT(registries, tag.getCompound("decorativeBlocks"));
		dyes.deserializeNBT(registries, tag.getCompound("dyes"));
		storageBlock.deserializeNBT(registries, tag.getCompound("storageBlock"));
		result = ItemStack.parse(registries, tag.getCompound("result")).orElse(ItemStack.EMPTY);
		slotMaterialInheritance.clear();
		ListTag inheritance = tag.getList("slotMaterialInheritance", Tag.TAG_COMPOUND);
		for (int i = 0; i < inheritance.size(); i++) {
			CompoundTag slotTag = inheritance.getCompound(i);
			slotMaterialInheritance.put(slotTag.getInt("slot"), slotTag.getBoolean("value"));
		}
		remainingParts.clear();
		ListTag remainingPartsTag = tag.getList("remainingParts", Tag.TAG_COMPOUND);
		for (int i = 0; i < remainingPartsTag.size(); i++) {
			CompoundTag partTag = remainingPartsTag.getCompound(i);
			ResourceLocation key = ResourceLocation.tryParse(partTag.getString("key"));
			if (key == null) {
				continue;
			}
			remainingParts.put(key, partTag.getInt("value"));
		}

		mainColor = tag.getInt("mainColor");
		accentColor = tag.getInt("accentColor");
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		saveData(tag, registries);
	}

	private void saveData(CompoundTag tag, HolderLookup.Provider registries) {
		tag.put("decorativeBlocks", decorativeBlocks.serializeNBT(registries));
		tag.put("dyes", dyes.serializeNBT(registries));
		tag.put("storageBlock", storageBlock.serializeNBT(registries));
		if (!result.isEmpty()) {
			tag.put("result", result.save(registries));
		}
		ListTag inheritance = new ListTag();
		slotMaterialInheritance.forEach((slot, value) -> {
			CompoundTag slotTag = new CompoundTag();
			slotTag.putInt("slot", slot);
			slotTag.putBoolean("value", value);
			inheritance.add(slotTag);
		});
		tag.put("slotMaterialInheritance", inheritance);
		ListTag remainingPartsTag = new ListTag();
		remainingParts.forEach((key, value) -> {
			CompoundTag partTag = new CompoundTag();
			partTag.putString("key", key.toString());
			partTag.putInt("value", value);
			remainingPartsTag.add(partTag);
		});
		tag.put("remainingParts", remainingPartsTag);

		tag.putInt("mainColor", mainColor);
		tag.putInt("accentColor", accentColor);
	}

	public void consumeIngredientsOnCraft() {
		ItemStack input = storageBlock.getStackInSlot(0);

		getItemDecorator(input).ifPresent(itemDecorator -> {
			if (!itemDecorator.consumesIngredientsOnCraft()) {
				return;
			}

			boolean hasMaterials = hasMaterials();
			MaterialLayout materialLayout = itemDecorator.getMaterialLayout(input);
			if ((!hasMaterials || materialLayout == MaterialLayout.NONE) && supportsAnyTint(itemDecorator, input)) {
				DecorationHelper.consumeDyePartsNeeded(decorateWithTints(itemDecorator, input).requiredDyeParts(), List.of(dyes), this.remainingParts, false);
			} else if (hasMaterials && materialLayout == MaterialLayout.BARREL) {
				Map<BarrelMaterial, ResourceLocation> originalMaterials = BarrelBlockItem.getUncompactedMaterials(input);
				DecorationHelper.consumeMaterials(this.remainingParts, List.of(decorativeBlocks), originalMaterials,
						getMaterialsToApply(!STORAGES_WIHOUT_TOP_INNER_TRIM.contains(input.getItem())), false);
			} else if (hasMaterials && materialLayout == MaterialLayout.SINGLE) {
				getSingleMaterialToApply().ifPresent(material -> DecorationHelper.consumeSimpleMaterial(this.remainingParts, List.of(decorativeBlocks),
						SimpleMaterialBlockItem.getMaterial(input), material, false));
			}

			setChanged();
			WorldHelper.notifyBlockUpdate(this);
		});

	}

	public Map<ResourceLocation, Integer> getPartsNeeded() {
		Map<ResourceLocation, Integer> partsNeeded = new HashMap<>();
		ItemStack storageStack = storageBlock.getStackInSlot(0);
		MaterialLayout materialLayout = getMaterialLayout();
		Optional<IItemDecorator> itemDecorator = getItemDecorator(storageStack);
		if ((!hasMaterials() || materialLayout == MaterialLayout.NONE)
				&& itemDecorator.map(decorator -> supportsAnyTint(decorator, storageStack)).orElse(false)) {
			itemDecorator.map(decorator -> decorateWithTints(decorator, storageStack).requiredDyeParts()).orElse(Collections.emptyMap())
					.forEach((tag, parts) -> partsNeeded.put(tag.location(), parts));
		} else if (materialLayout == MaterialLayout.BARREL) {
			partsNeeded.putAll(DecorationHelper.getMaterialPartsNeeded(BarrelBlockItem.getUncompactedMaterials(storageStack),
					getMaterialsToApply(!STORAGES_WIHOUT_TOP_INNER_TRIM.contains(storageStack.getItem()))));
		} else if (materialLayout == MaterialLayout.SINGLE) {
			getSingleMaterialToApply().ifPresent(
					material -> partsNeeded.putAll(DecorationHelper.getSimpleMaterialPartsNeeded(SimpleMaterialBlockItem.getMaterial(storageStack), material)));
		}

		return partsNeeded;
	}

	private Optional<ResourceLocation> getSingleMaterialToApply() {
		return DecorationHelper.getMaterialLocation(decorativeBlocks.getStackInSlot(TOP_INNER_TRIM_SLOT));
	}

	private boolean isValidDecorativeBlock(ItemStack stack) {
		return stack.getItem() instanceof BlockItem blockItem && !(stack.getItem() instanceof StorageBlockItem)
				&& Block.isShapeFullBlock(blockItem.getBlock().defaultBlockState().getShape(level, BlockPos.ZERO));
	}

	private Map<BarrelMaterial, ResourceLocation> getMaterialsToApply(boolean supportsInnerTrim) {
		Map<BarrelMaterial, ResourceLocation> materialsToApply = new EnumMap<>(BarrelMaterial.class);
		setMaterialsFromDecorativeBlocks(materialsToApply, supportsInnerTrim);
		return materialsToApply;
	}

	public int getMainColor() {
		return mainColor;
	}

	public void setMainColor(int mainColor) {
		this.mainColor = mainColor;
		updateResultAndSetChanged();
	}

	public int getAccentColor() {
		return accentColor;
	}

	public void setAccentColor(int accentColor) {
		this.accentColor = accentColor;
		updateResultAndSetChanged();
	}

	public Map<ResourceLocation, Integer> getPartsStored() {
		return remainingParts;
	}

	public void dropContents() {
		InventoryHelper.dropItems(decorativeBlocks, level, worldPosition);
		InventoryHelper.dropItems(dyes, level, worldPosition);
		InventoryHelper.dropItems(storageBlock, level, worldPosition);
	}

	@Override
	public void clearContent() {
		clearItemHandler(decorativeBlocks);
		clearItemHandler(dyes);
		clearItemHandler(storageBlock);
		result = ItemStack.EMPTY;
		missingDyes.clear();
		setChanged();
		if (level != null && !level.isClientSide) {
			WorldHelper.notifyBlockUpdate(this);
		}
	}

	private static void clearItemHandler(ItemStackHandler itemHandler) {
		for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
			itemHandler.setStackInSlot(slot, ItemStack.EMPTY);
		}
	}

	public record TintDecorationResult(ItemStack result, Map<TagKey<Item>, Integer> requiredDyeParts) {
		public static final TintDecorationResult EMPTY = new TintDecorationResult(ItemStack.EMPTY, Collections.emptyMap());
	}

	public interface IItemDecorator {
		default boolean consumesIngredientsOnCraft() {
			return true;
		}

		boolean supportsMaterials(ItemStack input);

		boolean supportsTints(ItemStack input);

		default boolean supportsMainTint(ItemStack input) {
			return supportsTints(input);
		}

		default boolean supportsAccentTint(ItemStack input) {
			return supportsTints(input);
		}

		boolean supportsTopInnerTrim(ItemStack input);

		default MaterialLayout getMaterialLayout(ItemStack input) {
			return supportsMaterials(input) ? MaterialLayout.BARREL : MaterialLayout.NONE;
		}

		ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, ResourceLocation> materialsToApply);

		default ItemStack decorateWithSimpleMaterial(ItemStack input, ResourceLocation materialToApply) {
			return ItemStack.EMPTY;
		}

		TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet);

		default List<ItemStack> getPreviewStackInputs(ItemStack input, boolean materialsInCraftingSlots) {
			return List.of(input);
		}

		default List<ItemStack> getPreviewVariants(ItemStack decoratedPreview) {
			return List.of(decoratedPreview);
		}
	}

	private static boolean isTintedStorage(ItemStack storage) {
		return StorageBlockItem.getMainColorFromComponentHolder(storage).isPresent() || StorageBlockItem.getAccentColorFromComponentHolder(storage).isPresent();
	}

	private static boolean colorsTransparentOrSameAs(ItemStack storage, int mainColorToSet, int accentColorToSet) {
		return (mainColorToSet == -1 || mainColorToSet == StorageBlockItem.getMainColorFromComponentHolder(storage).orElse(-1))
				&& (accentColorToSet == -1 || accentColorToSet == StorageBlockItem.getAccentColorFromComponentHolder(storage).orElse(-1));
	}

	public static final IItemDecorator STORAGE_DECORATOR = new IItemDecorator() {
		@Override
		public boolean supportsMaterials(ItemStack input) {
			return input.getItem() instanceof BarrelBlockItem && !isTintedStorage(input);
		}

		@Override
		public boolean supportsTints(ItemStack input) {
			return !(input.getItem() instanceof BarrelBlockItem) || BarrelBlockItem.getMaterials(input).isEmpty();
		}

		@Override
		public boolean supportsTopInnerTrim(ItemStack input) {
			return !STORAGES_WIHOUT_TOP_INNER_TRIM.contains(input.getItem());
		}

		@Override
		public MaterialLayout getMaterialLayout(ItemStack input) {
			return supportsMaterials(input) ? MaterialLayout.BARREL : MaterialLayout.NONE;
		}

		@Override
		public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, ResourceLocation> materialsToApply) {
			if (materialsToApply.isEmpty()) {
				return ItemStack.EMPTY;
			}

			Map<BarrelMaterial, ResourceLocation> materials = new EnumMap<>(BarrelMaterial.class);
			materials.putAll(BarrelBlockItem.getMaterials(input));
			BarrelBlockItem.uncompactMaterials(materials);

			materials.putAll(materialsToApply);

			BarrelBlockItem.compactMaterials(materials);

			if (allMaterialsMatch(materials, BarrelBlockItem.getMaterials(input))) {
				return ItemStack.EMPTY;
			}

			ItemStack result = input.copyWithCount(1);

			BarrelBlockItem.removeCoveredTints(result, materials);
			BarrelBlockItem.setMaterials(result, materials);

			return result;
		}

		@Override
		public TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
			if (colorsTransparentOrSameAs(input, mainColorToSet, accentColorToSet)) {
				return TintDecorationResult.EMPTY;
			}

			ItemStack result = input.copyWithCount(1);

			if (result.getItem() instanceof BlockItem blockItem && blockItem instanceof ITintableBlockItem tintableBlockItem) {
				if (mainColorToSet != -1) {
					tintableBlockItem.setMainColor(result, mainColorToSet);
				}
				if (accentColorToSet != -1) {
					tintableBlockItem.setAccentColor(result, accentColorToSet);
				}
			}

			return new TintDecorationResult(result, calculateRequiredDyes(mainColorToSet, accentColorToSet,
					StorageBlockItem.getMainColorFromComponentHolder(input).orElse(-1), StorageBlockItem.getAccentColorFromComponentHolder(input).orElse(-1)));

		}
	};

	public static final IItemDecorator SIMPLE_MATERIAL_DECORATOR = new IItemDecorator() {
		@Override
		public boolean supportsMaterials(ItemStack input) {
			return true;
		}

		@Override
		public boolean supportsTints(ItemStack input) {
			return false;
		}

		@Override
		public boolean supportsTopInnerTrim(ItemStack input) {
			return true;
		}

		@Override
		public MaterialLayout getMaterialLayout(ItemStack input) {
			return MaterialLayout.SINGLE;
		}

		@Override
		public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, ResourceLocation> materialsToApply) {
			return ItemStack.EMPTY;
		}

		@Override
		public ItemStack decorateWithSimpleMaterial(ItemStack input, ResourceLocation materialToApply) {
			if (SimpleMaterialBlockItem.materialMatches(input, materialToApply)) {
				return ItemStack.EMPTY;
			}

			ItemStack result = input.copyWithCount(1);
			SimpleMaterialBlockItem.setMaterial(result, materialToApply);
			return result;
		}

		@Override
		public TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
			return TintDecorationResult.EMPTY;
		}
	};

	static {
		ITEM_DECORATORS.put(stack -> stack.getItem() instanceof StorageBlockItem, STORAGE_DECORATOR);
		ITEM_DECORATORS.put(stack -> stack.getItem() instanceof SimpleMaterialBlockItem, SIMPLE_MATERIAL_DECORATOR);
		ITEM_DECORATORS.put(stack -> stack.getItem() instanceof PaintbrushItem, new IItemDecorator() {
			@Override
			public boolean consumesIngredientsOnCraft() {
				return false;
			}

			@Override
			public boolean supportsMaterials(ItemStack input) {
				return true;
			}

			@Override
			public boolean supportsTints(ItemStack input) {
				return true;
			}

			@Override
			public boolean supportsTopInnerTrim(ItemStack input) {
				return true;
			}

			@Override
			public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, ResourceLocation> materialsToApply) {
				BarrelBlockItem.compactMaterials(materialsToApply);

				if (allMaterialsMatch(materialsToApply, BarrelBlockItem.getMaterials(input))) {
					return ItemStack.EMPTY;
				}

				ItemStack result = input.copyWithCount(1);
				PaintbrushItem.setBarrelMaterials(result, materialsToApply);
				return result;
			}

			@Override
			public TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
				if ((mainColorToSet == -1 && accentColorToSet == -1)
						|| (mainColorToSet == PaintbrushItem.getMainColor(input) && accentColorToSet == PaintbrushItem.getAccentColor(input))) {
					return TintDecorationResult.EMPTY;
				}

				ItemStack result = input.copyWithCount(1);
				if (mainColorToSet != -1) {
					PaintbrushItem.setMainColor(result, mainColorToSet);
				}
				if (accentColorToSet != -1) {
					PaintbrushItem.setAccentColor(result, accentColorToSet);
				}
				return new TintDecorationResult(result, Collections.emptyMap());

			}

			@Override
			public List<ItemStack> getPreviewStackInputs(ItemStack input, boolean materialsInCraftingSlots) {
				if (materialsInCraftingSlots) {
					return List.of(new ItemStack(ModBlocks.LIMITED_BARREL_3_ITEM.get()));
				}

				return List.of(new ItemStack(ModBlocks.LIMITED_BARREL_3_ITEM.get()), new ItemStack(ModBlocks.CHEST_ITEM.get()),
						new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get()));
			}
		});
		ITEM_DECORATORS.put(stack -> stack.is(ItemTags.DYEABLE), new IItemDecorator() {
			@Override
			public boolean supportsMaterials(ItemStack input) {
				return false;
			}

			@Override
			public boolean supportsTints(ItemStack input) {
				return true;
			}

			@Override
			public boolean supportsAccentTint(ItemStack input) {
				return false;
			}

			@Override
			public boolean supportsTopInnerTrim(ItemStack input) {
				return false;
			}

			@Override
			public ItemStack decorateWithMaterials(ItemStack input, Map<BarrelMaterial, ResourceLocation> materialsToApply) {
				return ItemStack.EMPTY;
			}

			@Override
			public TintDecorationResult decorateWithTints(ItemStack input, int mainColorToSet, int accentColorToSet) {
				int currentColor = DyedItemColor.getOrDefault(input, -1);
				if (mainColorToSet == -1 || (currentColor == mainColorToSet)) {
					return TintDecorationResult.EMPTY;
				}

				ItemStack result = input.copyWithCount(1);
				result.set(DataComponents.DYED_COLOR, new DyedItemColor(FastColor.ARGB32.color(0, FastColor.ARGB32.red(mainColorToSet),
						FastColor.ARGB32.green(mainColorToSet), FastColor.ARGB32.blue(mainColorToSet)), true));

				return new TintDecorationResult(result, DecorationHelper.getDyePartsNeeded(mainColorToSet, -1, currentColor, -1, 24, 0));
			}
		});
	}
}
