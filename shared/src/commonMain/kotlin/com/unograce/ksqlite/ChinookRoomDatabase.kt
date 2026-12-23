package com.unograce.ksqlite

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(
    tableName = "Artist"
)
data class ArtistEntity(
    @PrimaryKey @ColumnInfo(name = "ArtistId") val artistId: Long,
    @ColumnInfo(name = "Name") val name: String?
)

@Entity(
    tableName = "Album",
    foreignKeys = [
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["ArtistId"],
            childColumns = ["ArtistId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["ArtistId"], name = "IFK_AlbumArtistId")]
)
data class AlbumEntity(
    @PrimaryKey @ColumnInfo(name = "AlbumId") val albumId: Long,
    @ColumnInfo(name = "Title") val title: String,
    @ColumnInfo(name = "ArtistId") val artistId: Long
)

@Entity(
    tableName = "Employee",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["EmployeeId"],
            childColumns = ["ReportsTo"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["ReportsTo"], name = "IFK_EmployeeReportsTo")]
)
data class EmployeeEntity(
    @PrimaryKey @ColumnInfo(name = "EmployeeId") val employeeId: Long,
    @ColumnInfo(name = "LastName") val lastName: String,
    @ColumnInfo(name = "FirstName") val firstName: String,
    @ColumnInfo(name = "Title") val title: String?,
    @ColumnInfo(name = "ReportsTo") val reportsTo: Long?,
    @ColumnInfo(name = "BirthDate") val birthDate: String?,
    @ColumnInfo(name = "HireDate") val hireDate: String?,
    @ColumnInfo(name = "Address") val address: String?,
    @ColumnInfo(name = "City") val city: String?,
    @ColumnInfo(name = "State") val state: String?,
    @ColumnInfo(name = "Country") val country: String?,
    @ColumnInfo(name = "PostalCode") val postalCode: String?,
    @ColumnInfo(name = "Phone") val phone: String?,
    @ColumnInfo(name = "Fax") val fax: String?,
    @ColumnInfo(name = "Email") val email: String?
)

@Entity(
    tableName = "Customer",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["EmployeeId"],
            childColumns = ["SupportRepId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["SupportRepId"], name = "IFK_CustomerSupportRepId")]
)
data class CustomerEntity(
    @PrimaryKey @ColumnInfo(name = "CustomerId") val customerId: Long,
    @ColumnInfo(name = "FirstName") val firstName: String,
    @ColumnInfo(name = "LastName") val lastName: String,
    @ColumnInfo(name = "Company") val company: String?,
    @ColumnInfo(name = "Address") val address: String?,
    @ColumnInfo(name = "City") val city: String?,
    @ColumnInfo(name = "State") val state: String?,
    @ColumnInfo(name = "Country") val country: String?,
    @ColumnInfo(name = "PostalCode") val postalCode: String?,
    @ColumnInfo(name = "Phone") val phone: String?,
    @ColumnInfo(name = "Fax") val fax: String?,
    @ColumnInfo(name = "Email") val email: String,
    @ColumnInfo(name = "SupportRepId") val supportRepId: Long?
)

@Entity(tableName = "Genre")
data class GenreEntity(
    @PrimaryKey @ColumnInfo(name = "GenreId") val genreId: Long,
    @ColumnInfo(name = "Name") val name: String?
)

@Entity(
    tableName = "Invoice",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["CustomerId"],
            childColumns = ["CustomerId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["CustomerId"], name = "IFK_InvoiceCustomerId")]
)
data class InvoiceEntity(
    @PrimaryKey @ColumnInfo(name = "InvoiceId") val invoiceId: Long,
    @ColumnInfo(name = "CustomerId") val customerId: Long,
    @ColumnInfo(name = "InvoiceDate") val invoiceDate: String,
    @ColumnInfo(name = "BillingAddress") val billingAddress: String?,
    @ColumnInfo(name = "BillingCity") val billingCity: String?,
    @ColumnInfo(name = "BillingState") val billingState: String?,
    @ColumnInfo(name = "BillingCountry") val billingCountry: String?,
    @ColumnInfo(name = "BillingPostalCode") val billingPostalCode: String?,
    @ColumnInfo(name = "Total") val total: Double
)

@Entity(tableName = "MediaType")
data class MediaTypeEntity(
    @PrimaryKey @ColumnInfo(name = "MediaTypeId") val mediaTypeId: Long,
    @ColumnInfo(name = "Name") val name: String?
)

@Entity(tableName = "Playlist")
data class PlaylistEntity(
    @PrimaryKey @ColumnInfo(name = "PlaylistId") val playlistId: Long,
    @ColumnInfo(name = "Name") val name: String?
)

@Entity(
    tableName = "Track",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["AlbumId"],
            childColumns = ["AlbumId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = GenreEntity::class,
            parentColumns = ["GenreId"],
            childColumns = ["GenreId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = MediaTypeEntity::class,
            parentColumns = ["MediaTypeId"],
            childColumns = ["MediaTypeId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["AlbumId"], name = "IFK_TrackAlbumId"),
        Index(value = ["GenreId"], name = "IFK_TrackGenreId"),
        Index(value = ["MediaTypeId"], name = "IFK_TrackMediaTypeId")
    ]
)
data class TrackEntity(
    @PrimaryKey @ColumnInfo(name = "TrackId") val trackId: Long,
    @ColumnInfo(name = "Name") val name: String,
    @ColumnInfo(name = "AlbumId") val albumId: Long?,
    @ColumnInfo(name = "MediaTypeId") val mediaTypeId: Long,
    @ColumnInfo(name = "GenreId") val genreId: Long?,
    @ColumnInfo(name = "Composer") val composer: String?,
    @ColumnInfo(name = "Milliseconds") val milliseconds: Long,
    @ColumnInfo(name = "Bytes") val bytes: Long?,
    @ColumnInfo(name = "UnitPrice") val unitPrice: Double
)

@Entity(
    tableName = "InvoiceLine",
    foreignKeys = [
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["InvoiceId"],
            childColumns = ["InvoiceId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["TrackId"],
            childColumns = ["TrackId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["InvoiceId"], name = "IFK_InvoiceLineInvoiceId"),
        Index(value = ["TrackId"], name = "IFK_InvoiceLineTrackId")
    ]
)
data class InvoiceLineEntity(
    @PrimaryKey @ColumnInfo(name = "InvoiceLineId") val invoiceLineId: Long,
    @ColumnInfo(name = "InvoiceId") val invoiceId: Long,
    @ColumnInfo(name = "TrackId") val trackId: Long,
    @ColumnInfo(name = "UnitPrice") val unitPrice: Double,
    @ColumnInfo(name = "Quantity") val quantity: Long
)

@Entity(
    tableName = "PlaylistTrack",
    primaryKeys = ["PlaylistId", "TrackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["PlaylistId"],
            childColumns = ["PlaylistId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["TrackId"],
            childColumns = ["TrackId"],
            onDelete = ForeignKey.NO_ACTION,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["TrackId"], name = "IFK_PlaylistTrackTrackId")]
)
data class PlaylistTrackEntity(
    @ColumnInfo(name = "PlaylistId") val playlistId: Long,
    @ColumnInfo(name = "TrackId") val trackId: Long
)

data class ChinookTableCounts(
    val albums: Long,
    val artists: Long,
    val customers: Long,
    val employees: Long,
    val genres: Long,
    val invoices: Long,
    val invoiceLines: Long,
    val mediaTypes: Long,
    val playlists: Long,
    val playlistTracks: Long,
    val tracks: Long
)

@Dao
interface ChinookDao {
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM Album) AS albums,
            (SELECT COUNT(*) FROM Artist) AS artists,
            (SELECT COUNT(*) FROM Customer) AS customers,
            (SELECT COUNT(*) FROM Employee) AS employees,
            (SELECT COUNT(*) FROM Genre) AS genres,
            (SELECT COUNT(*) FROM Invoice) AS invoices,
            (SELECT COUNT(*) FROM InvoiceLine) AS invoiceLines,
            (SELECT COUNT(*) FROM MediaType) AS mediaTypes,
            (SELECT COUNT(*) FROM Playlist) AS playlists,
            (SELECT COUNT(*) FROM PlaylistTrack) AS playlistTracks,
            (SELECT COUNT(*) FROM Track) AS tracks
        """
    )
    suspend fun countAllTables(): ChinookTableCounts

    @Query("SELECT COUNT(*) FROM Genre")
    suspend fun countGenres(): Long
}

@Database(
    entities = [
        AlbumEntity::class,
        ArtistEntity::class,
        CustomerEntity::class,
        EmployeeEntity::class,
        GenreEntity::class,
        InvoiceEntity::class,
        InvoiceLineEntity::class,
        MediaTypeEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        TrackEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ChinookRoomDatabase : RoomDatabase() {
    abstract fun chinookDao(): ChinookDao
}
