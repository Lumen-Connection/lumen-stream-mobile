package com.lumenconnection.stream

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lumenconnection.stream.db.AppDatabase
import com.lumenconnection.stream.library.LibraryDatabase
import org.junit.rules.ExternalResource

/** [Graph] com bancos em memória, para testar o que fala com ele direto. */
class TestGraph : ExternalResource() {
    val context: Context get() = ApplicationProvider.getApplicationContext()

    override fun before() {
        Graph.init(context)
        Graph.use(
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build(),
            Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).allowMainThreadQueries().build(),
        )
    }
}
