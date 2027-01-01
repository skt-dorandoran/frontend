package org.duckdns.dorandoran.callaiassistant.stt

/** 실시간 자막 한 조각. [start]는 통화 자막을 시작한 뒤의 시각(초)이고, 같은 말의 중간 결과와 확정 결과를 잇는 데 쓴다. */
data class RealtimeSttPayload(
    val text: String,
    val start: Double? = null,
    /** 말이 끝났으면 true. 다음 말은 새 말풍선에 쓴다. */
    val speechFinal: Boolean = false,
    /** 마지막 낱말이 끝난 시각(초). */
    val end: Double? = null
)
