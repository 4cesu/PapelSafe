package io.github.x4cesu.papelsafe.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import io.github.x4cesu.papelsafe.domain.PaperType
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** [number] and [note] are encrypted. */
@Entity(tableName = "document")
data class DocumentRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: PaperType,
    val name: String,
    val owner: String,
    val number: String,
    val note: String,
    val warnDays: String,
)

/** One issue of a paper. Renewing adds a new one, and the newest is the current one. */
@Entity(
    tableName = "version",
    foreignKeys = [ForeignKey(DocumentRow::class, ["id"], ["documentId"], onDelete = ForeignKey.CASCADE)],
    indices = [androidx.room.Index("documentId")],
)
data class VersionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val issued: LocalDate?,
    val expires: LocalDate?,
    val createdAt: Long,
)

@Entity(
    tableName = "page",
    foreignKeys = [ForeignKey(VersionRow::class, ["id"], ["versionId"], onDelete = ForeignKey.CASCADE)],
    indices = [androidx.room.Index("versionId")],
)
data class PageRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val versionId: Long, val position: Int, val file: String)

data class VersionWithPages(@Embedded val version: VersionRow, @Relation(parentColumn = "id", entityColumn = "versionId") val pages: List<PageRow>)

data class DocumentWithVersions(
    @Embedded val document: DocumentRow,
    @Relation(entity = VersionRow::class, parentColumn = "id", entityColumn = "documentId") val versions: List<VersionWithPages>,
)

@Dao
interface PaperDao {
    @Transaction
    @Query("SELECT * FROM document ORDER BY id")
    fun watch(): Flow<List<DocumentWithVersions>>

    @Transaction
    @Query("SELECT * FROM document ORDER BY id")
    suspend fun read(): List<DocumentWithVersions>

    @Insert suspend fun add(document: DocumentRow): Long
    @Update suspend fun change(document: DocumentRow)
    @Insert suspend fun add(version: VersionRow): Long
    @Update suspend fun change(version: VersionRow)
    @Insert suspend fun add(pages: List<PageRow>)

    @Query("DELETE FROM page WHERE versionId = :versionId")
    suspend fun deletePages(versionId: Long)

    @Query("DELETE FROM version WHERE id = :id")
    suspend fun deleteVersion(id: Long)

    @Query("DELETE FROM document WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM document")
    suspend fun deleteAll()

    @Query("SELECT file FROM page")
    suspend fun files(): List<String>
}

class Converters {
    @TypeConverter fun dateToText(date: LocalDate?): String? = date?.toString()
    @TypeConverter fun textToDate(text: String?): LocalDate? = text?.let(LocalDate::parse)
}

@Database([DocumentRow::class, VersionRow::class, PageRow::class], version = 1)
@TypeConverters(Converters::class)
abstract class PaperDatabase : RoomDatabase() {
    abstract fun papers(): PaperDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, PaperDatabase::class.java, "papers.db").build()
    }
}
