package com.haval.yamlauncher

import android.os.Parcel
import android.os.Parcelable

data class M6StationInfo(
    var id: Long = 0L,
    var name: String? = null,
    var band: Int = 0,
    var freqKhz: Int = 0,
    var searchStatus: Int = 0,
    var valid: Int = 0,
    var stereo: Int = 0,
    var insertTimes: Long = 0L
) : Parcelable {
    constructor(parcel: Parcel) : this(
        id = parcel.readLong(),
        name = parcel.readString(),
        band = parcel.readInt(),
        freqKhz = parcel.readInt(),
        searchStatus = parcel.readInt(),
        valid = parcel.readInt(),
        stereo = parcel.readInt(),
        insertTimes = parcel.readLong()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeLong(id)
        parcel.writeString(name)
        parcel.writeInt(band)
        parcel.writeInt(freqKhz)
        parcel.writeInt(searchStatus)
        parcel.writeInt(valid)
        parcel.writeInt(stereo)
        parcel.writeLong(insertTimes)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<M6StationInfo> {
        override fun createFromParcel(parcel: Parcel): M6StationInfo = M6StationInfo(parcel)
        override fun newArray(size: Int): Array<M6StationInfo?> = arrayOfNulls(size)
    }
}
