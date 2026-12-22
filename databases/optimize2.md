
Tips for Best Performance With Multiple Tables Over HTTPS

• Create your indexes before packing and run `VACUUM`: Before running `CompressedPagePacker`, create all `CREATE INDEX` definitions your queries need and run `VACUUM`; on the source database. That packs related table and index pages contiguously, maximizing cache hits in `HttpsRangeVfs`'s 64 KB chunks.

• Increase `CompressedPageVfs`'s `cacheCapacity` for JOINs: Multi-table joins jump back and forth between the main table's B-tree pages and index/joined table pages. Raising `cacheCapacity` from `32` to `128` or `256` pages (~1 MB–2 MB RAM) prevents SQLite from repeatedly decompressing the same B-tree root/interior pages during joins.

• Set `PRAGMA temp_store = MEMORY;` on the inner connection: When running complex `ORDER BY` or `GROUP BY` queries across multiple tables, SQLite sometimes creates temporary B-trees. Executing `PRAGMA temp_store = MEMORY;` right after opening `innerDb` ensures temporary sort tables stay in RAM instead of trying to write to your read-only VFS.
