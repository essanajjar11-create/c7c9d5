package com.c7c9d5.data.db

import androidx.room.TypeConverter
import com.c7c9d5.data.model.ActiveTransport
import com.c7c9d5.data.model.ConflictPolicy
import com.c7c9d5.data.model.DestinationType
import com.c7c9d5.data.model.DropDeliveryStatus
import com.c7c9d5.data.model.SortingTemplate
import com.c7c9d5.data.model.SyncDirection
import com.c7c9d5.data.model.TransferDirection
import com.c7c9d5.data.model.TransferStatus

class C7C9D5TypeConverters {
    @TypeConverter fun fromDestinationType(value: DestinationType): String = value.name
    @TypeConverter fun toDestinationType(value: String): DestinationType = DestinationType.valueOf(value)

    @TypeConverter fun fromConflictPolicy(value: ConflictPolicy): String = value.name
    @TypeConverter fun toConflictPolicy(value: String): ConflictPolicy = ConflictPolicy.valueOf(value)

    @TypeConverter fun fromSyncDirection(value: SyncDirection): String = value.name
    @TypeConverter fun toSyncDirection(value: String): SyncDirection = SyncDirection.valueOf(value)

    @TypeConverter fun fromSortingTemplate(value: SortingTemplate): String = value.name
    @TypeConverter fun toSortingTemplate(value: String): SortingTemplate = SortingTemplate.valueOf(value)

    @TypeConverter fun fromTransferDirection(value: TransferDirection): String = value.name
    @TypeConverter fun toTransferDirection(value: String): TransferDirection = TransferDirection.valueOf(value)

    @TypeConverter fun fromActiveTransport(value: ActiveTransport): String = value.name
    @TypeConverter fun toActiveTransport(value: String): ActiveTransport = ActiveTransport.valueOf(value)

    @TypeConverter fun fromTransferStatus(value: TransferStatus): String = value.name
    @TypeConverter fun toTransferStatus(value: String): TransferStatus = TransferStatus.valueOf(value)

    @TypeConverter fun fromDropDeliveryStatus(value: DropDeliveryStatus): String = value.name
    @TypeConverter fun toDropDeliveryStatus(value: String): DropDeliveryStatus = DropDeliveryStatus.valueOf(value)
}
