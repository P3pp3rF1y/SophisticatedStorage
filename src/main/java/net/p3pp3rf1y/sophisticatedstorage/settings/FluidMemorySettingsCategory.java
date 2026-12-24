package net.p3pp3rf1y.sophisticatedstorage.settings;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.settings.ISettingsCategory;

import java.util.Objects;

public final class FluidMemorySettingsCategory implements ISettingsCategory<FluidMemorySettingsCategory, FluidMemorySettingsCategory.Data> {
	public static final String NAME = "fluidMemory";
	private final Runnable save;
	private Data data;

	public FluidMemorySettingsCategory(Data data, Runnable save) {
		this.data = data;
		this.save = save;
	}

	public boolean isInitialized() {
		return data.initialized;
	}

	public SimpleFluidContent getRemembered() {
		return data.remembered;
	}

	public boolean setRemembered(FluidStack fluid) {
		SimpleFluidContent identity = SimpleFluidContent.copyOf(fluid.copyWithAmount(1));
		if (data.initialized && identity.equals(data.remembered)) {
			return false;
		}
		data.initialized = true;
		data.remembered = identity;
		save.run();
		return true;
	}

	@Override
	public void reloadFrom(Data data) {
		this.data = data;
	}

	@Override
	public void overwriteWith(FluidMemorySettingsCategory otherCategory) {
		setRemembered(otherCategory.getRemembered().copy());
	}

	@Override
	public boolean isLargerThanNumberOfSlots(int slots) {
		return false;
	}

	@Override
	public void copyTo(FluidMemorySettingsCategory otherCategory, int startFromSlot, int slotOffset) {
	}

	@Override
	public void deleteSlotSettingsFrom(int slotIndex) {
	}

	public Data getData() {
		return data;
	}

	public static final class Data implements ContainerContents.ISettingsCategoryData<Data> {
		public static final Codec<Data> CODEC = RecordCodecBuilder
				.create(instance -> instance
						.group(Codec.BOOL.optionalFieldOf("initialized", false).forGetter(data -> data.initialized),
								SimpleFluidContent.CODEC.optionalFieldOf("fluid", SimpleFluidContent.EMPTY).forGetter(Data::getRemembered))
						.apply(instance, Data::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, data -> data.initialized,
				SimpleFluidContent.STREAM_CODEC, Data::getRemembered, Data::new);
		private boolean initialized;
		private SimpleFluidContent remembered;

		public Data() {
			this(false, SimpleFluidContent.EMPTY);
		}

		public Data(boolean initialized, SimpleFluidContent remembered) {
			this.initialized = initialized;
			this.remembered = SimpleFluidContent.copyOf(remembered.copy().copyWithAmount(1));
		}

		public SimpleFluidContent getRemembered() {
			return remembered;
		}

		@Override
		public String id() {
			return NAME;
		}

		@Override
		public Data copy() {
			return new Data(initialized, remembered);
		}

		@Override
		public void reloadFrom(Data other) {
			initialized = other.initialized;
			remembered = other.remembered;
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof Data other && initialized == other.initialized && remembered.equals(other.remembered);
		}

		@Override
		public int hashCode() {
			return Objects.hash(initialized, remembered);
		}
	}
}
