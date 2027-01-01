package org.duckdns.dorandoran.callaiassistant.voiceclone

/** 모델 입력 하나. [data]는 FloatArray나 LongArray다. */
internal class OnnxInput(val name: String, val data: Any, vararg val shape: Long) {
    init {
        val size = when (data) {
            is FloatArray -> data.size
            is LongArray -> data.size
            else -> throw IllegalArgumentException("unsupported input: $name")
        }
        require(size.toLong() == shape.fold(1L, Long::times)) { "wrong shape: $name" }
    }
}

/** ONNX 모델 하나. 출력은 첫 번째 것만 쓴다. 실패하면 IllegalStateException을 던진다. */
internal class OnnxModel(path: String, threads: Int) : AutoCloseable {
    private var handle = nativeOpen(path, threads)

    fun run(stop: OnnxStop, vararg inputs: OnnxInput): FloatArray {
        check(handle != 0L) { "closed" }
        return nativeRun(
            handle, stop.handle,
            Array(inputs.size) { inputs[it].name }, Array(inputs.size) { inputs[it].data }, Array(inputs.size) { inputs[it].shape }
        )
    }

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    private companion object {
        init {
            System.loadLibrary("onnx_model")
        }

        @JvmStatic
        external fun nativeOpen(path: String, threads: Int): Long

        @JvmStatic
        external fun nativeRun(handle: Long, stop: Long, names: Array<String>, data: Array<Any>, shapes: Array<LongArray>): FloatArray

        @JvmStatic
        external fun nativeClose(handle: Long)
    }
}

/** 실행 중인 모델을 다른 스레드에서 멈출 때 쓴다. 멈춘 모델은 IllegalStateException을 던진다. */
internal class OnnxStop : AutoCloseable {
    internal var handle = nativeCreate()
        private set

    @Synchronized
    fun stop() {
        if (handle != 0L) nativeStop(handle)
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    private companion object {
        init {
            System.loadLibrary("onnx_model")
        }

        @JvmStatic
        external fun nativeCreate(): Long

        @JvmStatic
        external fun nativeStop(handle: Long)

        @JvmStatic
        external fun nativeClose(handle: Long)
    }
}
