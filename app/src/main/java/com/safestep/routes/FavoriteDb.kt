package com.safestep.routes

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class FavoriteDb(private val app: Context) : SQLiteOpenHelper(app,"favorites.db",null,1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE favorites (id INTEGER PRIMARY KEY, name TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, osm INTEGER, keypoint TEXT UNIQUE NOT NULL)")
        val old = app.getSharedPreferences("preferences",0).getString("favorites","[]") ?: "[]"
        decodePlaces(old).asReversed().forEach { insert(db,it) }
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion:Int, newVersion:Int) = Unit
    private fun key(p:Point) = listOf(p.lat,p.lon,p.osmId).joinToString("/")
    private fun insert(db:SQLiteDatabase,item:Place) {
        val p=item.second
        db.execSQL("INSERT OR IGNORE INTO favorites(name,lat,lon,osm,keypoint) VALUES (?,?,?,?,?)",
            arrayOf<Any?>(item.first,p.lat,p.lon,p.osmId,key(p)))
    }
    fun add(item:Place) = insert(writableDatabase,item)
    fun remove(p:Point) = writableDatabase.delete("favorites","keypoint=?",arrayOf(key(p)))
    fun rename(p:Point,name:String) {
        require(name.isNotBlank() && name.trim().length<=60)
        writableDatabase.execSQL("UPDATE favorites SET name=? WHERE keypoint=?",arrayOf(name.trim(),key(p)))
    }
    fun list():List<Place> = readableDatabase.rawQuery("SELECT name,lat,lon,osm FROM favorites ORDER BY id DESC",null).use { rows ->
        buildList {
            while(rows.moveToNext()) add(rows.getString(0) to Point(rows.getDouble(1),rows.getDouble(2),
                if(rows.isNull(3)) null else rows.getLong(3)))
        }
    }
}
