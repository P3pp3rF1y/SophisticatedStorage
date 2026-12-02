package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TankPrimaryOffsetTest {
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.unloadServerConfig();
	}

	@Test
	void getPrimaryResolvesTranslatedSecondaryAfterSaveLoad() {
		BlockPos sourcePrimaryPos = new BlockPos(4, 70, 9);
		TankBlockEntity sourceSecondary = secondary(sourcePrimaryPos.above(), new BlockPos(0, -1, 0));
		CompoundTag saved = save(sourceSecondary);
		BlockPos destinationPrimaryPos = new BlockPos(-12, 95, 32);
		Fixture fixture = fixture(destinationPrimaryPos);
		TankBlockEntity destinationSecondary = tank(destinationPrimaryPos.above());

		load(destinationSecondary, saved);
		fixture.add(destinationSecondary);

		assertEquals(destinationPrimaryPos, destinationSecondary.getControlledStorageBlockPos());
		assertSame(fixture.primary(), destinationSecondary.getPrimary().orElseThrow());
	}

	@Test
	void saveAdditionalPreservesPrimaryOffsetAfterReload() {
		BlockPos sourcePrimaryPos = new BlockPos(4, 70, 9);
		TankBlockEntity sourceSecondary = secondary(sourcePrimaryPos.above(), new BlockPos(0, -1, 0));
		CompoundTag saved = save(sourceSecondary);
		TankBlockEntity destinationSecondary = tank(new BlockPos(-12, 96, 32));
		load(destinationSecondary, saved);

		CompoundTag roundTripped = save(destinationSecondary);

		assertEquals(new BlockPos(0, -1, 0).asLong(), roundTripped.getLongOr("tankPrimaryOffset", 0));
	}

	@Test
	void loadAdditionalNormalizesZeroOffsetToPrimary() {
		BlockPos pos = new BlockPos(3, 72, -6);
		TankBlockEntity tank = tank(pos);
		CompoundTag data = new CompoundTag();
		data.putLong("tankPrimaryOffset", BlockPos.ZERO.asLong());

		load(tank, data);

		assertTrue(tank.isPrimary());
		assertEquals(pos, tank.getControlledStorageBlockPos());
	}

	@Test
	void saveAdditionalRemovesStalePrimaryOffsetForPrimary() {
		TankBlockEntity tank = tank(new BlockPos(3, 72, -6));
		CompoundTag saved = new CompoundTag();
		saved.putLong("tankPrimaryOffset", new BlockPos(4, 2, 1).asLong());

		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registryAccess());
		output.store(saved);
		tank.saveAdditional(output);
		CompoundTag result = output.buildResult();

		assertFalse(result.contains("tankPrimaryOffset"));
	}

	@Test
	void getUpdateTagPreservesSecondaryOffsetAcrossLoad() {
		BlockPos primaryPos = new BlockPos(4, 70, 9);
		Fixture fixture = fixture(primaryPos);
		TankBlockEntity secondary = secondary(primaryPos.above(), new BlockPos(0, -1, 0));
		fixture.add(secondary);
		TankBlockEntity loaded = tank(primaryPos.above());

		CompoundTag updateTag = secondary.getUpdateTag(registryAccess());
		load(loaded, updateTag);

		assertEquals(primaryPos, loaded.getControlledStorageBlockPos());
		assertEquals(new BlockPos(0, -1, 0).asLong(), updateTag.getLongOr("tankPrimaryOffset", 0));
	}

	@Test
	void getPrimaryResolvesUpperWhenPrimaryArrivesLater() {
		BlockPos primaryPos = new BlockPos(4, 70, 9);
		ServerLevel level = mock(ServerLevel.class);
		Map<BlockPos, TankBlockEntity> members = new HashMap<>();
		TankBlockEntity secondary = secondary(primaryPos.above(), new BlockPos(0, -1, 0));
		secondary.setLevel(level);
		members.put(secondary.getBlockPos(), secondary);
		when(level.hasChunkAt(any())).thenReturn(true);
		when(level.getBlockEntity(any())).thenAnswer(call -> members.get(call.getArgument(0)));
		Optional<TankBlockEntity> beforePrimaryArrives = secondary.getPrimary();
		TankBlockEntity primary = tank(primaryPos);
		loadHeight(primary, 2);
		primary.setLevel(level);

		members.put(primaryPos, primary);
		Optional<TankBlockEntity> afterPrimaryArrives = secondary.getPrimary();

		assertTrue(beforePrimaryArrives.isEmpty());
		assertSame(primary, afterPrimaryArrives.orElseThrow());
	}

	@Test
	void restoreMovingRenderStackTreatsAbsoluteSelfPrimaryAsCanonical() {
		BlockPos pos = new BlockPos(11, 64, 5);
		TankBlockEntity tank = tank(pos);
		tank.setLevel(level());
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK.get());
		stack.set(ModDataComponents.TANK_HEIGHT, 2);

		tank.restoreMovingRenderStack(stack, pos);

		assertTrue(tank.isPrimary());
		assertEquals(2, tank.getHeight());
		assertEquals(pos, tank.getControlledStorageBlockPos());
	}

	@Test
	void restoreMovingRenderStackConvertsAbsolutePrimaryToSecondaryOffset() {
		BlockPos secondaryPos = new BlockPos(11, 64, 5);
		BlockPos primaryPos = new BlockPos(-8, 48, 21);
		TankBlockEntity tank = tank(secondaryPos);
		tank.setLevel(level());

		tank.restoreMovingRenderStack(new ItemStack(ModBlocks.GOLD_TANK.get()), primaryPos);

		assertFalse(tank.isPrimary());
		assertEquals(primaryPos, tank.getControlledStorageBlockPos());
	}

	private static TankBlockEntity secondary(BlockPos pos, BlockPos primaryOffset) {
		TankBlockEntity secondary = tank(pos);
		CompoundTag saved = new CompoundTag();
		saved.putLong("tankPrimaryOffset", primaryOffset.asLong());
		load(secondary, saved);
		return secondary;
	}

	private static Fixture fixture(BlockPos primaryPos) {
		ServerLevel level = level();
		Map<BlockPos, TankBlockEntity> members = new HashMap<>();
		TankBlockEntity primary = tank(primaryPos);
		loadHeight(primary, 2);
		primary.setLevel(level);
		members.put(primaryPos, primary);
		when(level.hasChunkAt(any())).thenReturn(true);
		when(level.getBlockEntity(any())).thenAnswer(call -> members.get(call.getArgument(0)));
		return new Fixture(level, members, primary);
	}

	private static void loadHeight(TankBlockEntity tank, int height) {
		CompoundTag saved = new CompoundTag();
		saved.putInt("tankHeight", height);
		load(tank, saved);
	}

	private static CompoundTag save(TankBlockEntity tank) {
		return ValueIOHelper.collectOutputToTag(registryAccess(), tank::saveAdditional);
	}

	private static void load(TankBlockEntity tank, CompoundTag saved) {
		tank.loadAdditional(TagValueInput.create(ProblemReporter.DISCARDING, registryAccess(), saved));
	}

	private static TankBlockEntity tank(BlockPos pos) {
		return new TankBlockEntity(pos, ModBlocks.GOLD_TANK.get().defaultBlockState());
	}

	private static RegistryAccess registryAccess() {
		return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
	}

	private static ServerLevel level() {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(registryAccess());
		return level;
	}

	private record Fixture(ServerLevel level, Map<BlockPos, TankBlockEntity> members, TankBlockEntity primary) {
		private void add(TankBlockEntity tank) {
			tank.setLevel(level);
			members.put(tank.getBlockPos(), tank);
		}
	}
}
