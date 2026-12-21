package net.p3pp3rf1y.sophisticatedstorage.util;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

public class StreamCodecs {
	public static final StreamCodec<FriendlyByteBuf, String> WOOD_TYPE_STREAM_CODEC = StreamCodec.of((buf, name) -> buf.writeUtf(name),
			FriendlyByteBuf::readUtf);

	private StreamCodecs() {
		// Utility class, no instantiation
	}
}
