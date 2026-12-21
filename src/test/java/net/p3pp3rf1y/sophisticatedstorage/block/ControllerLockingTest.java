package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ControllerLockingTest {
	@Test
	void toggleLockLocksAndUnlocksPhysicalAndWirelessStoragesTogether() {
		try (Fixture fixture = new Fixture()) {
			ILockable physical = fixture.addPhysicalStorage(new BlockPos(1, 0, 0), StorageState.UNLOCKED);
			ILockable wireless = fixture.addWirelessStorage(new BlockPos(8, 0, 0), StorageState.UNLOCKED);
			BlockPos linkedNonStorage = new BlockPos(10, 0, 0);
			fixture.controller.linked.add(linkedNonStorage);

			fixture.controller.toggleLock();

			assertTrue(physical.isLocked());
			assertTrue(wireless.isLocked());

			fixture.controller.toggleLock();

			assertFalse(physical.isLocked());
			assertFalse(wireless.isLocked());
			verify(physical, times(2)).toggleLock();
			verify(wireless, times(2)).toggleLock();
			fixture.world.verify(() -> WorldHelper.getLoadedBlockEntity(null, linkedNonStorage, ILockable.class), never());
		}
	}

	@Test
	void toggleLockLocksOnlyUnlockedStoragesBeforeUnlockingTheWholeNetwork() {
		try (Fixture fixture = new Fixture()) {
			ILockable physical = fixture.addPhysicalStorage(new BlockPos(1, 0, 0), StorageState.LOCKED_HIDDEN);
			ILockable wireless = fixture.addWirelessStorage(new BlockPos(8, 0, 0), StorageState.UNLOCKED);

			fixture.controller.toggleLock();

			assertTrue(physical.isLocked());
			assertTrue(wireless.isLocked());
			verify(physical, never()).toggleLock();
			verify(wireless).toggleLock();

			fixture.controller.toggleLock();

			assertFalse(physical.isLocked());
			assertFalse(wireless.isLocked());
			verify(physical).toggleLock();
			verify(wireless, times(2)).toggleLock();
		}
	}

	@Test
	void toggleLockVisibilityIncludesWirelessStoragesAndIgnoresUnlockedStorages() {
		try (Fixture fixture = new Fixture()) {
			ILockable physical = fixture.addPhysicalStorage(new BlockPos(1, 0, 0), StorageState.LOCKED_VISIBLE);
			ILockable wireless = fixture.addWirelessStorage(new BlockPos(8, 0, 0), StorageState.LOCKED_HIDDEN);
			ILockable unlocked = fixture.addWirelessStorage(new BlockPos(9, 0, 0), StorageState.UNLOCKED);

			fixture.controller.toggleLockVisibility();

			assertTrue(physical.shouldShowLock());
			assertTrue(wireless.shouldShowLock());
			verify(physical, never()).toggleLockVisibility();
			verify(unlocked, never()).toggleLockVisibility();

			fixture.controller.toggleLockVisibility();

			assertFalse(physical.shouldShowLock());
			assertFalse(wireless.shouldShowLock());
			verify(physical).toggleLockVisibility();
			verify(wireless, times(2)).toggleLockVisibility();
			verify(unlocked, never()).toggleLockVisibility();
		}
	}

	@Test
	void toggleLockDispatchesToAWirelessDoubleChestAnchorOnlyOnce() {
		try (Fixture fixture = new Fixture()) {
			DoubleChest chest = fixture.doubleChest(StorageState.UNLOCKED);

			fixture.controller.toggleLock();

			assertTrue(chest.main().isLocked());
			verify(chest.main()).toggleLock();
			verify(chest.other(), never()).toggleLock();
		}
	}

	@Test
	void toggleLockVisibilityDispatchesToAWirelessDoubleChestAnchorOnlyOnce() {
		try (Fixture fixture = new Fixture()) {
			DoubleChest chest = fixture.doubleChest(StorageState.LOCKED_HIDDEN);

			fixture.controller.toggleLockVisibility();

			assertTrue(chest.main().shouldShowLock());
			verify(chest.main()).toggleLockVisibility();
			verify(chest.other(), never()).toggleLockVisibility();
		}
	}

	@Test
	void toggleLockAffectsOnlyConnectedMembersOfALinkedStorageGroup() {
		try (Fixture fixture = new Fixture()) {
			LinkedGroup group = fixture.linkedGroup(StorageState.UNLOCKED);

			fixture.controller.toggleLock();

			assertTrue(group.physical().isLocked());
			assertTrue(group.wireless().isLocked());
			verify(group.unconnected(), never()).toggleLock();
			fixture.world.verify(() -> WorldHelper.getLoadedBlockEntity(null, group.unconnectedPos(), ILockable.class), never());
		}
	}

	@Test
	void toggleLockUnlocksOnlyConnectedMembersOfALinkedStorageGroup() {
		try (Fixture fixture = new Fixture()) {
			LinkedGroup group = fixture.linkedGroup(StorageState.LOCKED_HIDDEN);

			fixture.controller.toggleLock();

			assertFalse(group.physical().isLocked());
			assertFalse(group.wireless().isLocked());
			assertTrue(group.unconnected().isLocked());
			verify(group.unconnected(), never()).toggleLock();
		}
	}

	@Test
	void toggleLockVisibilityAffectsOnlyConnectedMembersOfALinkedStorageGroup() {
		try (Fixture fixture = new Fixture()) {
			LinkedGroup group = fixture.linkedGroup(StorageState.LOCKED_HIDDEN);

			fixture.controller.toggleLockVisibility();

			assertTrue(group.physical().shouldShowLock());
			assertTrue(group.wireless().shouldShowLock());
			assertFalse(group.unconnected().shouldShowLock());
			verify(group.unconnected(), never()).toggleLockVisibility();
		}
	}

	@Test
	void toggleLockSkipsUnavailableStoragesAndKeepsStorageBlockPositionsUnchanged() {
		try (Fixture fixture = new Fixture()) {
			BlockPos physicalPos = new BlockPos(1, 0, 0);
			ILockable physical = fixture.addPhysicalStorage(physicalPos, StorageState.UNLOCKED);
			ILockable wireless = fixture.addWirelessStorage(new BlockPos(8, 0, 0), StorageState.UNLOCKED);
			fixture.controller.positions.add(new BlockPos(12, 0, 0));

			fixture.controller.toggleLock();

			assertTrue(physical.isLocked());
			assertTrue(wireless.isLocked());
			assertEquals(Set.of(physicalPos, new BlockPos(12, 0, 0)), fixture.controller.getStorageBlockPositions());
		}
	}

	private enum StorageState {
		UNLOCKED, LOCKED_HIDDEN, LOCKED_VISIBLE
	}

	private record DoubleChest(ILockable main, ILockable other) {
	}

	private record LinkedGroup(ILockable physical, ILockable wireless, ILockable unconnected, BlockPos unconnectedPos) {
	}

	private static class Fixture implements AutoCloseable {
		private final MockedStatic<WorldHelper> world = mockStatic(WorldHelper.class);
		private final TestController controller = mock(TestController.class, CALLS_REAL_METHODS);

		private Fixture() {
			controller.positions = new ArrayList<>();
			controller.linked = new HashSet<>();
			controller.members = new HashMap<>();
		}

		private DoubleChest doubleChest(StorageState state) {
			BlockPos mainPos = new BlockPos(8, 0, 0);
			BlockPos otherPos = new BlockPos(9, 0, 0);
			ILockable main = addWirelessStorage(mainPos, state);
			ILockable other = addWirelessStorage(otherPos, state);
			ChestBlockEntity mainChest = mock(ChestBlockEntity.class);
			ChestBlockEntity otherChest = mock(ChestBlockEntity.class);
			when(mainChest.getMainPos()).thenReturn(mainPos);
			when(otherChest.getMainPos()).thenReturn(mainPos);
			world.when(() -> WorldHelper.getBlockEntity(null, mainPos, ChestBlockEntity.class)).thenReturn(Optional.of(mainChest));
			world.when(() -> WorldHelper.getBlockEntity(null, otherPos, ChestBlockEntity.class)).thenReturn(Optional.of(otherChest));
			controller.members.put(mainPos, Set.of(mainPos, otherPos));
			controller.members.put(otherPos, Set.of(mainPos, otherPos));
			return new DoubleChest(main, other);
		}

		private LinkedGroup linkedGroup(StorageState state) {
			BlockPos physicalPos = new BlockPos(1, 0, 0);
			BlockPos wirelessPos = new BlockPos(8, 0, 0);
			BlockPos unconnectedPos = new BlockPos(10, 0, 0);
			ILockable physical = addPhysicalStorage(physicalPos, state);
			ILockable wireless = addWirelessStorage(wirelessPos, state);
			ILockable unconnected = addUnconnectedStorage(unconnectedPos, StorageState.LOCKED_HIDDEN);
			controller.positions.remove(wirelessPos);
			controller.members.put(physicalPos, Set.of(physicalPos, wirelessPos));
			return new LinkedGroup(physical, wireless, unconnected, unconnectedPos);
		}

		private ILockable addPhysicalStorage(BlockPos pos, StorageState state) {
			controller.positions.add(pos);
			return addUnconnectedStorage(pos, state);
		}

		private ILockable addWirelessStorage(BlockPos pos, StorageState state) {
			controller.linked.add(pos);
			return addPhysicalStorage(pos, state);
		}

		private ILockable addUnconnectedStorage(BlockPos pos, StorageState state) {
			ILockable storage = mock(ILockable.class);
			AtomicBoolean locked = new AtomicBoolean(state != StorageState.UNLOCKED);
			AtomicBoolean visible = new AtomicBoolean(state == StorageState.LOCKED_VISIBLE);
			when(storage.isLocked()).thenAnswer(invocation -> locked.get());
			when(storage.shouldShowLock()).thenAnswer(invocation -> visible.get());
			doAnswer(invocation -> {
				locked.set(!locked.get());
				return null;
			}).when(storage).toggleLock();
			doAnswer(invocation -> {
				visible.set(!visible.get());
				return null;
			}).when(storage).toggleLockVisibility();
			world.when(() -> WorldHelper.getLoadedBlockEntity(null, pos, ILockable.class)).thenReturn(Optional.of(storage));
			return storage;
		}

		@Override
		public void close() {
			world.close();
		}
	}

	private static class TestController extends ControllerBlockEntity {
		private List<BlockPos> positions;
		private Set<BlockPos> linked;
		private Map<BlockPos, Set<BlockPos>> members;

		private TestController() {
			super(BlockPos.ZERO, mock(BlockState.class));
		}

		@Override
		public List<BlockPos> getStoragePositions() {
			return positions;
		}

		@Override
		public Set<BlockPos> getLinkedBlocks() {
			return linked;
		}

		@Override
		protected Set<BlockPos> getStorageMemberPositions(BlockPos pos) {
			return members.getOrDefault(pos, Set.of(pos));
		}
	}
}
