package com.statusmonitor.app.data.db

import androidx.room.TypeConverter
import com.statusmonitor.app.core.model.ServiceStatus

class Converters {
    @TypeConverter
    fun statusToString(status: ServiceStatus): String = status.name

    @TypeConverter
    fun stringToStatus(value: String): ServiceStatus =
        runCatching { ServiceStatus.valueOf(value) }.getOrDefault(ServiceStatus.UNKNOWN)
}
