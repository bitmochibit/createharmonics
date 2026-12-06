package me.mochibit.createharmonics.foundation.network

import io.netty.buffer.ByteBuf
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import net.minecraft.core.BlockPos
import net.minecraft.core.UUIDUtil
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.TagParser
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
class StreamCodecSerializer<T>(
    private val name: String,
    private val codec: StreamCodec<in RegistryFriendlyByteBuf, T>,
) : KSerializer<T> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: T) {
        val buf = (encoder as? FriendlyByteBufEncoder)?.buf as? RegistryFriendlyByteBuf
            ?: throw SerializationException("$name requires FriendlyByteBufEncoder over a RegistryFriendlyByteBuf")
        codec.encode(buf, value)
    }

    override fun deserialize(decoder: Decoder): T {
        val buf = (decoder as? FriendlyByteBufDecoder)?.buf as? RegistryFriendlyByteBuf
            ?: throw SerializationException("$name requires FriendlyByteBufDecoder over a RegistryFriendlyByteBuf")
        return codec.decode(buf)
    }
}

private val VEC3_STREAM_CODEC: StreamCodec<ByteBuf, Vec3> = StreamCodec.of(
    { buf, v -> buf.writeDouble(v.x); buf.writeDouble(v.y); buf.writeDouble(v.z) },
    { buf -> Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()) },
)

object BlockPosSerializer : KSerializer<BlockPos> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("net.minecraft.core.BlockPos", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: BlockPos) {
        if (encoder is FriendlyByteBufEncoder) encoder.buf.writeBlockPos(value)
        else encoder.encodeLong(value.asLong())
    }

    override fun deserialize(decoder: Decoder): BlockPos =
        if (decoder is FriendlyByteBufDecoder) decoder.buf.readBlockPos()
        else BlockPos.of(decoder.decodeLong())
}

object CompoundTagSerializer : KSerializer<CompoundTag> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("net.minecraft.nbt.CompoundTag", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: CompoundTag) {
        if (encoder is FriendlyByteBufEncoder) encoder.buf.writeNbt(value)
        else encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): CompoundTag =
        if (decoder is FriendlyByteBufDecoder) decoder.buf.readNbt() ?: CompoundTag()
        else TagParser.parseTag(decoder.decodeString())
}

val MinecraftNetworkSerializerModule =
    SerializersModule {
        contextual(BlockPosSerializer)
        contextual(CompoundTagSerializer)
        contextual(StreamCodecSerializer("java.util.UUID", UUIDUtil.STREAM_CODEC))
        contextual(StreamCodecSerializer("net.minecraft.world.phys.Vec3", VEC3_STREAM_CODEC))
        contextual(StreamCodecSerializer("net.minecraft.world.item.ItemStack", ItemStack.OPTIONAL_STREAM_CODEC))
    }