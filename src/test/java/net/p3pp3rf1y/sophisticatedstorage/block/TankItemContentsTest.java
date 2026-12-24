package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class TankItemContentsTest {
	@BeforeAll
	static void bootstrap() {
		StorageTankTestBootstrap.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageTankTestBootstrap.clearConfig();
	}

	@Test
	void readAndWritePreserveOverCapacityFluidAndSparseInventorySlots() {
		ItemStack original = portableTank();
		CompoundTag canonical = TankItemContents.read(original);
		ItemStack restored = original.copy();
		TankItemContents.clearContents(restored);

		TankItemContents.write(restored, canonical);

		assertPortableContents(restored);
		assertEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), restored.getTag().getUUID(StorageWrapper.UUID_TAG));
		assertEquals(original.getTag().getCompound("tankUpgrades"), restored.getTag().getCompound("tankUpgrades"));
		assertEquals(original.getTag().getCompound("tankContainers"), restored.getTag().getCompound("tankContainers"));
	}

	@Test
	void drainOnAnItemCopyDoesNotChangeTheOriginalFluid() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);

		assertTrue(ItemStack.isSameItemSameTags(unchanged, original));
		assertEquals(199000, FluidStack.loadFluidStackFromNBT(copy.getTag().getCompound("fluidContents")).getAmount());
		assertPortableContents(original);
	}

	@Test
	void removingAnUpgradeFromAnItemCopyDoesNotChangeTheOriginalUpgrades() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		copy.getTag().put("fluidContents", new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000).writeToNBT(new CompoundTag()));
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getUpgradeHandler().setStackInSlot(2, ItemStack.EMPTY);

		assertTrue(ItemStack.isSameItemSameTags(unchanged, original));
		assertFalse(copy.getTag().contains("tankUpgrades"));
		assertPortableContents(original);
	}

	@Test
	void removingAContainerFromAnItemCopyDoesNotChangeTheOriginalContainers() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getContainerInventory().setStackInSlot(3, ItemStack.EMPTY);

		assertTrue(ItemStack.isSameItemSameTags(unchanged, original));
		assertEquals(1, copy.getTag().getCompound("tankContainers").getList("Items", 10).size());
		assertEquals(4, copy.getTag().getCompound("tankContainers").getInt("Size"));
		assertEquals(4, wrapper.getContainerInventory().getStackInSlot(1).getCount());
		assertTrue(wrapper.getContainerInventory().getStackInSlot(3).isEmpty());
		assertPortableContents(original);
	}

	@Test
	void clearContentsRemovesOnlyCanonicalContentsAndRetainsPortableMetadata() {
		ItemStack stack = portableTank();
		ItemStack expected = stack.copy();
		expected.getTag().remove("fluidContents");
		expected.getTag().remove("tankUpgrades");
		expected.getTag().remove("tankContainers");

		TankItemContents.clearContents(stack);

		assertFalse(TankItemContents.hasContents(stack));
		assertTrue(TankItemContents.hasPortableData(stack));
		assertTrue(ItemStack.isSameItemSameTags(expected, stack));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void snapshotContentsRestoresEmptyRememberedTankSettings(boolean packed) {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, packed);
		ItemStack source = moving.getWrappedStorageStack();
		ItemStack original = source.copy();

		ItemStack snapshot = MovingTankContents.snapshotContents(source.copy(), moving);
		TankFluidHandler handler = new TankItemStorageWrapper(snapshot).getTankFluidHandler();

		assertTrue(handler.getFluidInTank(0).isEmpty());
		assertTrue(TankItemContents.flag(snapshot, "locked", false));
		assertTrue(rememberedFluid(snapshot).isFluidEqual(water));
		assertTrue(ItemStack.isSameItemSameTags(original, source));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillRejectsDifferentTagsAfterSnapshotRestore(boolean packed) {
		TankItemStorageWrapper moving = emptyMovingTankRemembering(rememberedWater(), packed);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving);
		TankFluidHandler handler = new TankItemStorageWrapper(snapshot).getTankFluidHandler();

		int rejected = handler.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);

		assertEquals(0, rejected);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillSimulatesMatchingTagsAfterSnapshotRestore(boolean packed) {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, packed);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving);
		TankFluidHandler handler = new TankItemStorageWrapper(snapshot).getTankFluidHandler();

		int accepted = handler.fill(new FluidStack(water, 100), FluidAction.SIMULATE);

		assertEquals(100, accepted);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void prepareDropPreservesTheEmptyPackedTanksLockMemory() {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, true);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving);
		ItemStack drop = snapshot.copy();

		TankItemContents.prepareDrop(drop);

		assertTrue(TankItemContents.flag(drop, "locked", false));
		assertTrue(rememberedFluid(drop).isFluidEqual(water));
		assertTrue(ItemStack.isSameItemSameTags(snapshot, drop));
	}

	@Test
	void prepareDropClearsLockMemoryOnlyOnTheUnpackedDropCopy() {
		TankItemStorageWrapper moving = emptyMovingTankRemembering(rememberedWater(), false);
		moving.getWrappedStorageStack().setHoverName(Component.literal("Moving tank"));
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving);
		ItemStack original = snapshot.copy();
		ItemStack drop = snapshot.copy();
		ItemStack expected = snapshot.copy();
		expected.removeTagKey("locked");
		expected.removeTagKey("tankFluidMemory");

		TankItemContents.prepareDrop(drop);

		assertFalse(drop.getTag().contains("locked"));
		assertFalse(drop.getTag().contains("tankFluidMemory"));
		assertEquals(Component.literal("Moving tank"), drop.getHoverName());
		assertTrue(ItemStack.isSameItemSameTags(expected, drop));
		assertEquals(expected.getCount(), drop.getCount());
		assertTrue(TankItemContents.flag(snapshot, "locked", false));
		assertTrue(snapshot.getTag().contains("tankFluidMemory"));
		assertTrue(ItemStack.isSameItemSameTags(original, snapshot));
	}

	private static TankItemStorageWrapper emptyMovingTankRemembering(FluidStack water, boolean packed) {
		ItemStack original = new ItemStack(ModBlocks.TANK_ITEM.get());
		TankItemStorageWrapper moving = new TankItemStorageWrapper(original);
		moving.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		TankItemContents.setFlag(original, "locked", true);
		moving.updateFluidLock(true);
		moving.getTankFluidHandler().drain(water.getAmount(), FluidAction.EXECUTE);
		TankItemContents.setFlag(original, "packed", packed);
		return moving;
	}

	private static FluidStack rememberedWater() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.getOrCreateTag().putString("identity", "Distinct fluid");
		return water;
	}

	private static FluidStack rememberedFluid(ItemStack stack) {
		CompoundTag settings = TankItemContents.read(stack).getCompound(StorageWrapper.SETTINGS_TAG);
		return FluidMemorySettingsCategory.readIdentity(settings.getCompound(FluidMemorySettingsCategory.NAME));
	}

	private static ItemStack portableTank() {
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		FluidStack fluid = new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 200000);
		CompoundTag fluidIdentity = new CompoundTag();
		fluidIdentity.putString("identity", "Distinct fluid");
		fluid.setTag(fluidIdentity);
		ItemStack upgrade = new ItemStack(ModItems.PUMP_UPGRADE.get());
		upgrade.setHoverName(Component.literal("Configured pump"));
		ItemStack input = new ItemStack(Items.BUCKET, 4);
		ItemStack output = new ItemStack(Items.WATER_BUCKET);
		output.setHoverName(Component.literal("Container result"));
		ItemStackHandler upgrades = new ItemStackHandler(3);
		upgrades.setStackInSlot(2, upgrade);
		ItemStackHandler containers = new ItemStackHandler(4);
		containers.setStackInSlot(1, input);
		containers.setStackInSlot(3, output);
		stack.getOrCreateTag().put("fluidContents", fluid.writeToNBT(new CompoundTag()));
		TankItemContents.setUpgradeSlots(stack, 3);
		stack.getTag().put("tankUpgrades", upgrades.serializeNBT());
		stack.getTag().put("tankContainers", containers.serializeNBT());
		stack.getTag().putUUID(StorageWrapper.UUID_TAG, java.util.UUID.randomUUID());
		TankItemContents.height(stack, 3);
		TankItemContents.setFlag(stack, "packed", true);
		TankItemContents.setFlag(stack, "locked", true);
		TankItemContents.setFlag(stack, "lockVisible", false);
		TankItemContents.setFlag(stack, "showsTier", false);
		TankItemContents.setFlag(stack, "upgradesVisible", false);
		TankItemContents.mode(stack, "dispense_fluid");
		stack.setHoverName(Component.literal("Portable tank"));
		return stack;
	}

	private static void assertPortableContents(ItemStack stack) {
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack);
		FluidStack fluid = wrapper.getTankFluidHandler().getFluidInTank(0);
		assertEquals(200000, fluid.getAmount());
		assertEquals("Distinct fluid", fluid.getTag().getString("identity"));
		assertEquals(96000, wrapper.getCapacity());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(0).isEmpty());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(1).isEmpty());
		assertEquals(Component.literal("Configured pump"), wrapper.getUpgradeHandler().getStackInSlot(2).getHoverName());
		assertTrue(wrapper.getContainerInventory().getStackInSlot(0).isEmpty());
		assertEquals(4, wrapper.getContainerInventory().getStackInSlot(1).getCount());
		assertTrue(wrapper.getContainerInventory().getStackInSlot(2).isEmpty());
		assertEquals(Component.literal("Container result"), wrapper.getContainerInventory().getStackInSlot(3).getHoverName());
	}
}
