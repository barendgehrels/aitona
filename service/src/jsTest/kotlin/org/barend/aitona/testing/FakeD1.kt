package org.barend.aitona.testing

import kotlinx.coroutines.await
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.RateLimiter
import org.barend.aitona.importer.Schema

// Test doubles of the Cloudflare bindings, in plain JavaScript: D1 over Node's own SQLite
// (node:sqlite, in memory), so the service's SQL runs for real, and a rate limiter.

private val createFakeD1: dynamic = js(
    """
    (function () {
      var sqlite = require('node:sqlite');
      var db = new sqlite.DatabaseSync(':memory:');
      function plain(row) { return row === undefined ? null : Object.assign({}, row); }
      function statement(sql, params) {
        return {
          bind: function () { return statement(sql, Array.prototype.slice.call(arguments)); },
          first: function () {
            try { var s = db.prepare(sql); return Promise.resolve(plain(s.get.apply(s, params))); }
            catch (e) { return Promise.reject(e); }
          },
          raw: function () {
            try { var s = db.prepare(sql); return Promise.resolve(s.all.apply(s, params).map(function (r) { return Object.values(r); })); }
            catch (e) { return Promise.reject(e); }
          },
          all: function () {
            try { var s = db.prepare(sql); return Promise.resolve({ results: s.all.apply(s, params).map(plain) }); }
            catch (e) { return Promise.reject(e); }
          },
          run: function () {
            try { return Promise.resolve(this.runNow()); } catch (e) { return Promise.reject(e); }
          },
          runNow: function () {
            var s = db.prepare(sql);
            var r = s.run.apply(s, params);
            return { success: true, meta: { changes: Number(r.changes) } };
          }
        };
      }
      return function () {
        return {
          prepare: function (sql) { return statement(sql, []); },
          batch: function (statements) {
            try {
              db.exec('BEGIN');
              var results = statements.map(function (s) { return s.runNow(); });
              db.exec('COMMIT');
              return Promise.resolve(results);
            } catch (e) {
              db.exec('ROLLBACK');
              return Promise.reject(e);
            }
          },
          exec: function (sql) { db.exec(sql); }
        };
      };
    })
    """
)

/** A new, empty in-memory D1 with the program tables (users, sessions, password tokens, media). */
fun fakeD1(): D1Database {
    val db = createFakeD1()()
    Schema.createStatements().forEach { db.exec(it) }
    return db.unsafeCast<D1Database>()
}

private val createFakeRateLimiter: dynamic = js(
    """
    (function (limit) {
      var counts = {};
      return {
        limit: function (options) {
          counts[options.key] = (counts[options.key] || 0) + 1;
          return Promise.resolve({ success: counts[options.key] <= limit });
        }
      };
    })
    """
)

/** A rate limiter that allows [limit] calls per key. */
fun fakeRateLimiter(limit: Int): RateLimiter = createFakeRateLimiter(limit).unsafeCast<RateLimiter>()

/** The rows of ai_edit_history, in their order: "user action table id detail" */
suspend fun historyRows(db: D1Database): List<String> {
    val rows: dynamic = db.prepare("SELECT user_id, at, action, table_name, record_id, detail FROM ai_edit_history ORDER BY id").all<Any>().await()
    val results: Array<dynamic> = rows.results
    return results.map { "${it.user_id} ${it.action} ${it.table_name} ${it.record_id} ${it.detail}" }
}
