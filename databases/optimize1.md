You are mainly trading away write support, maximum raw performance, and automatic schema migrations in exchange for a self-contained, zero-C-build, encrypted, compressed, and streamable KMP database.
Here is an honest breakdown of the trade-offs in your current architecture (Room KMP → CompressedPageVfs → SQLite3MultipleCiphers → HttpsRangeVfs):

1. Read-Only Restriction (No Local Writes or Room Migrations)

• No INSERT / UPDATE / DELETE: Because both CompressedPageVfs and HttpsRangeVfs are read-only, you cannot mutate data or cache user state inside this database. If your app needs local user data (bookmarks, history, notes), keep a second, normal local Room database for writable state and query both separately.
• Room schema migrations must be bypassed: Room normally writes user_version or runs ALTER TABLE when opening a database. If your remote database schema changes, you must ship a matching app update (or recreate the database cleanly) rather than relying on Room's automatic migrations.

2. Double-SQLite & Kotlin Interop Overhead

• Two SQLite pagers running per query: Every inner page read goes through the inner SQLite connection, crosses the C-to-Kotlin VFS boundary into CompressedPageVfs, runs a SELECT on the outer SQLite connection, decrypts in C (ChaCha20), and decompresses in Kotlin (PageCodec).
• Where it hurts: Point lookups and paginated queries (like ChinookRepository.loadTableRows with LIMIT 60) will feel instant. However, unindexed full-table scans or heavy multi-table JOINs across tens of thousands of pages will trigger thousands of Kotlin VFS crossings and decompression calls, making them noticeably slower than a plain local SQLite file.

3. Network Latency & Cold-Start Behavior Over HTTPS

• Synchronous blocking I/O on xRead: SQLite's VFS read() is synchronous. When HttpsRangeVfs misses its 64 KB chunk cache, the calling coroutine thread blocks until the HTTP Range request completes. Every Room query must run on Dispatchers.IO (never Dispatchers.Main), and JS / WasmJs targets cannot use blocking HTTP calls.
• Random-access amplification on cold cache: A query that touches scattered B-tree interior pages and leaf pages across a large database can trigger several sequential HTTP round-trips before returning the first row, making query latency sensitive to mobile network ping times.
• No offline mode by default: Unless your HttpRangeClient persists fetched 64 KB chunks to disk (a disk-backed chunk cache), closing the app or clearing memory means re-fetching pages over the network next time.

4. Storage & Memory Overhead

• Double caching in RAM: SQLite maintains its own page cache for both the inner and outer connections, plus CompressedPageVfs caches uncompressed pages (cacheCapacity) and HttpsRangeVfs caches raw 64 KB network chunks. On memory-constrained devices, keep those cache sizes tuned (e.g., 2–8 MB total) so you don't hit OOMs.
• Outer container overhead: Storing pages inside an outer SQLite pages table adds ~5%–10% B-tree framing overhead compared to a custom raw binary offset table—though that is usually more than paid back by Zstd + dictionary compression.

5. Upstream Fork Maintenance

• Maintaining a fork of manriif/ksqlite: Because upstream ksqlite is marked experimental and didn't include Kotlin VFS trampolines yet, you will need to rebase or cherry-pick when upstream updates SQLite versions or Kotlin compiler targets. (Contributing your ManagedVirtualFileSystem + compress work upstream as a PR would eliminate this!)
If any of these trade-offs is a concern for your app—such as adding a persistent disk cache to HttpRangeClient for offline support, tuning cache sizes / indexes for heavy joins, or preparing a clean PR to upstream your VFS additions to ksqlite—let me know which one you'd like to optimize!
