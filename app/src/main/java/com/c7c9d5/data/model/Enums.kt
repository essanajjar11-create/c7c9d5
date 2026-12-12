package com.c7c9d5.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class DestinationType {
    PC_HUB,
    USB_OTG,
    MTP_DEVICE
}

@Serializable
enum class ConflictPolicy {
    SKIP_IDENTICAL,
    AUTO_RENAME,
    KEEP_NEWER
}

@Serializable
enum class SyncDirection {
    ONE_WAY_APPEND,
    TWO_WAY_NON_DESTRUCTIVE
}

@Serializable
enum class SortingTemplate(val pattern: String) {
    YYYY_MM("YYYY/MM"),
    YYYY_MM_DD("YYYY/MM/DD"),
    DEVICE_YYYY_MM("Device/YYYY/MM"),
    FILE_TYPE("FileType"),
    FLAT("Flat")
}

@Serializable
enum class TransferDirection {
    PHONE_TO_PC,
    PC_TO_PHONE_DROP,
    OTG_BACKUP,
    MTP_IMPORT
}

@Serializable
enum class ActiveTransport {
    NONE,
    WIFI,
    USB_ADB,
    USB_OTG,
    USB_MTP
}

@Serializable
enum class CompressionMode {
    RAW,
    ZSTD
}

@Serializable
enum class TransferStatus {
    IN_PROGRESS,
    VERIFIED,
    PAUSED,
    ABORTED,
    FAILED
}

@Serializable
enum class DropDeliveryStatus {
    QUEUED,
    DOWNLOADING,
    DELIVERED,
    FAILED
}
