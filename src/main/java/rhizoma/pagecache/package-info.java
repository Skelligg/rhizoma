/**
 * Keeps finished reader pages in memory for a short time, so a crowd sent by a video costs one
 * page build a minute and not one per visit.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Page cache")
package rhizoma.pagecache;
