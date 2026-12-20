// Copyright 2025 Friday, Apache-2.0. Personal fork: cents, local dates, atomic import and capture.
package com.friday.wimm.data.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.friday.wimm.data.model.Transaction

class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, "qinghe.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE transactions (
            id INTEGER PRIMARY KEY AUTOINCREMENT, amount INTEGER NOT NULL, merchant TEXT NOT NULL,
            category TEXT NOT NULL, source TEXT NOT NULL, timestamp TEXT NOT NULL, note TEXT NOT NULL,
            type TEXT NOT NULL, transactionNo TEXT UNIQUE, dataSource TEXT NOT NULL, created TEXT NOT NULL,
            counted INTEGER NOT NULL)""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private fun cursorToTransaction(cursor: android.database.Cursor) = with(cursor) {
        Transaction(
            id = getLong(getColumnIndexOrThrow("id")),
            amount = getLong(getColumnIndexOrThrow("amount")),
            merchant = getString(getColumnIndexOrThrow("merchant")),
            category = getString(getColumnIndexOrThrow("category")),
            source = getString(getColumnIndexOrThrow("source")),
            timestamp = getString(getColumnIndexOrThrow("timestamp")),
            note = getString(getColumnIndexOrThrow("note")),
            type = getString(getColumnIndexOrThrow("type")),
            transactionNo = getString(getColumnIndexOrThrow("transactionNo")),
            dataSource = getString(getColumnIndexOrThrow("dataSource")),
            created = getString(getColumnIndexOrThrow("created")),
            counted = getInt(getColumnIndexOrThrow("counted")) == 1
        )
    }

    fun getAllTransactions(): List<Transaction> {
        val transactions = mutableListOf<Transaction>()
        readableDatabase.query("transactions", null, null, null, null, null, "timestamp DESC, created DESC, id DESC").use {
            while (it.moveToNext()) transactions.add(cursorToTransaction(it))
        }
        return transactions
    }

    fun save(transaction: Transaction): Long {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("amount", transaction.amount)
            put("merchant", transaction.merchant)
            put("category", transaction.category)
            put("source", transaction.source)
            put("timestamp", transaction.timestamp)
            put("note", transaction.note)
            put("type", transaction.type)
            put("transactionNo", transaction.transactionNo)
            put("dataSource", transaction.dataSource)
            put("created", transaction.created)
            put("counted", transaction.counted)
        }
        if (transaction.id == 0L) return db.insertOrThrow("transactions", null, values)
        check(db.update("transactions", values, "id=?", arrayOf(transaction.id.toString())) == 1)
        return transaction.id
    }

    fun insertTransactions(transactions: List<Transaction>): Int {
        val db = writableDatabase
        var insertedCount = 0
        db.beginTransaction()
        try {
            val keys = getAllTransactions().mapNotNullTo(hashSetOf()) { it.transactionNo }
            for (transaction in transactions) {
                if (!keys.add(requireNotNull(transaction.transactionNo))) continue
                save(transaction)
                insertedCount++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return insertedCount
    }

    fun deleteTransaction(id: Long) {
        val db = writableDatabase
        db.delete("transactions", "id = ?", arrayOf(id.toString()))
    }
}
