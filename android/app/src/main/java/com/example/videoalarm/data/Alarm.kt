package com.example.videoalarm.data

import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePickerState
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import androidx.room.TypeConverters

@Entity
data class Alarm @OptIn(ExperimentalMaterial3Api::class) constructor(
    @PrimaryKey(autoGenerate = true)
    val id: Long,
    val name: String,
    @TypeConverters(TimeConverters::class)
    val clockTime: TimePickerState,
    @TypeConverters(DateConverters::class)
    val date: DatePickerState,
    val isActive: Boolean,
    @TypeConverters(DaysOfWeekConverters::class)
    val daysOfWeek: MutableList<Boolean>,
//    @TypeConverters(UriConverters::class)
//    val videoUri: Uri?,
    val fileName : String
){
    @OptIn(ExperimentalMaterial3Api::class)
    fun getTime() : String{
        return "%02d:%02d".format(clockTime.hour, clockTime.minute)
    }

    fun getDays(): String {
        var str : String = ""
        for(b in daysOfWeek){
            str = if(b) str.plus("1")
            else str.plus("0")
        }
        return str
    }
}
//class UriConverters{
//    @TypeConverter
//    fun fromUri(uri: Uri?): String? {
//        return uri?.toString()
//    }
//
//    @TypeConverter
//    fun toUri(uriString: String?): Uri? {
//        return uriString?.let { Uri.parse(it) }
//    }
//}

@OptIn(ExperimentalMaterial3Api::class)
class DateConverters{
    @TypeConverter
    fun fromDate(date: Long) : DatePickerState{
        return DatePickerState(java.util.Locale.getDefault(), initialSelectedDateMillis = if(date == 0L) null else date)
    }

    @TypeConverter
    fun DatePickerStateToDate(datePickerState: DatePickerState) : Long {
        return datePickerState.selectedDateMillis ?: 0L
    }
}

class DaysOfWeekConverters{
    @TypeConverter
    fun fromDaysOfWeek(days: String) : MutableList<Boolean>{
        val list = mutableListOf(false,false,false,false,false,false,false)
        for(i in days.indices){
            val ch = days[i]
            if(ch == '1') list[i] = true
        }
        return list
    }

    @TypeConverter
    fun MutableListToDaysOfWeek(list: MutableList<Boolean>) : String {
        var str : String = ""
        for(b in list){
            str = if(b) str.plus("1")
                  else str.plus("0")
        }
        return str
    }
}

class TimeConverters{
    @OptIn(ExperimentalMaterial3Api::class)
    @TypeConverter
    fun fromClockTime(time: Int): TimePickerState {
        val hour = time/60
        val minute = time%60
        return TimePickerState(
            hour,
            minute,
            false
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @TypeConverter
    fun TimePickerStateToClockTime(value: TimePickerState): Int {
        return value.hour*60+value.minute;
    }

    /*
    //String <-> TimePickerState
    @OptIn(ExperimentalMaterial3Api::class)
    @TypeConverter
    fun fromClockTime(time: String): TimePickerState {
        val times = time.split(":")
        return TimePickerState(
            times[0].toInt(),
            times[1].toInt(),
            false
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @TypeConverter
    fun TimePickerStateToClockTime(value: TimePickerState): String {
        return "${value.hour}:${value.minute}"
    }
     */
}
