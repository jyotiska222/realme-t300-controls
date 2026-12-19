package com.jyotiska.t300control.protocol

import java.util.UUID

object T300Constants {
    val CUSTOM_SPP_UUID: UUID = UUID.fromString("0000079a-d102-11e1-9b23-00025b00a5a5")
    val GENERIC_SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    const val DEFAULT_MAC = "B0:A3:F2:6D:21:DE"
    const val DEFAULT_RFCOMM_CHANNEL = 10

    const val SOF: Byte = 0xAA.toByte()
    const val RESPONSE_FLAG = 0x8000

    // Query Command IDs
    const val CMD_GET_CAPABILITIES = 256   // 0x0100
    const val CMD_GET_MTU = 257            // 0x0101
    const val CMD_GET_VENDOR_ID = 258      // 0x0102
    const val CMD_GET_PRODUCT_ID = 259     // 0x0103
    const val CMD_GET_PROTO_VER = 260      // 0x0104
    const val CMD_GET_FW_VER = 261         // 0x0105
    const val CMD_GET_BATTERY = 262        // 0x0106
    const val CMD_GET_KEY_FUNCTIONS = 264  // 0x0108
    const val CMD_GET_WEAR_STATUS = 265    // 0x0109
    const val CMD_GET_NOISE_LEVEL = 268    // 0x010C
    const val CMD_GET_SWITCH_STATUS = 269  // 0x010D
    const val CMD_GET_EQ_STATUS = 271      // 0x010F
    const val CMD_GET_VOLUME = 272         // 0x0110
    const val CMD_GET_AUTO_POWEROFF = 273  // 0x0111
    const val CMD_GET_MULTI_CONNECT = 274  // 0x0112
    const val CMD_GET_ANC_CYCLE = 277      // 0x0115
    const val CMD_GET_CUSTOM_EQ = 290      // 0x0122
    const val CMD_GET_BASS_ENGINE = 292    // 0x0124

    // Event Subscription
    const val CMD_REG_NOTIFICATION = 514   // 0x0202

    // Setter Command IDs
    const val CMD_SET_FIND_MODE = 1024          // 0x0400
    const val CMD_SET_KEY_FUNCTION = 1025       // 0x0401
    const val CMD_SET_SWITCH_FEATURE = 1027     // 0x0403
    const val CMD_SET_NOISE_MODE = 1028         // 0x0404
    const val CMD_COMPACTNESS_DETECT = 1029     // 0x0405
    const val CMD_SET_EQ_STATUS = 1030          // 0x0406
    const val CMD_SET_VOLUME_BOOST = 1031       // 0x0407
    const val CMD_SET_AUTO_POWEROFF_TIME = 1034 // 0x040A
    const val CMD_SET_MULTI_CONNECT = 1035      // 0x040B
    const val CMD_SET_ANC_CYCLE = 1037          // 0x040D
    const val CMD_SET_EQ_INFO = 1048            // 0x0418
    const val CMD_SET_BASS_ENGINE = 1051        // 0x041B
    const val CMD_SET_SPATIAL_AUDIO = 1054      // 0x041E

    // Switch Feature IDs (cmd 1027 / 269)
    const val FEATURE_WEAR_DETECT = 5       // 0x05
    const val FEATURE_GAME_MODE_ALT = 6     // 0x06
    const val FEATURE_GAME_MODE = 8         // 0x08 (Primary on T300)
    const val FEATURE_ENHANCE_VOICE = 12    // 0x0C
    const val FEATURE_DUAL_CONNECT = 17     // 0x11
    const val FEATURE_HIGH_QUALITY = 24     // 0x18
    const val FEATURE_SPATIAL_3D = 27       // 0x1B
    const val FEATURE_DYNAMIC_BASS = 29     // 0x1D

    // Noise Mode raw wire values
    const val NOISE_NORMAL = 0x01
    const val NOISE_TRANSPARENCY = 0x02
    const val NOISE_ADAPTIVE = 0x04
    const val NOISE_ANC = 0x08
    const val NOISE_WIND = 0x10

    // EQ Preset raw wire values
    const val EQ_BALANCED = 0x00
    const val EQ_BASS_BOOST = 0x01
    const val EQ_CLEAR = 0x02
    const val EQ_PURE_BASS = 0x03
}
