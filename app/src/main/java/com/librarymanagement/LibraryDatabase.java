package com.librarymanagement;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class LibraryDatabase extends SQLiteOpenHelper {
    static final int LOAN_DAYS = 14;

    record Book(long id, String code, String title, String author, int copies, int onLoan) {
        int available() {
            return copies - onLoan;
        }
    }

    record Loan(long id, String bookCode, String bookTitle, String borrower, LocalDate issued,
                LocalDate due, LocalDate returned) {
        boolean overdue(LocalDate today) {
            return returned == null && due.isBefore(today);
        }
    }

    static final class ValidationException extends Exception {
        ValidationException(String message) {
            super(message);
        }
    }

    private static final String BOOKS = "SELECT b.*, (SELECT COUNT(*) FROM loans l "
            + "WHERE l.book_id = b.id AND l.returned_on IS NULL) AS on_loan FROM books b";

    LibraryDatabase(Context context) {
        super(context, "library.db", null, 1);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE books (id INTEGER PRIMARY KEY, code TEXT NOT NULL UNIQUE, "
                + "title TEXT NOT NULL, author TEXT NOT NULL, copies INTEGER NOT NULL CHECK(copies > 0))");
        db.execSQL("CREATE TABLE loans (id INTEGER PRIMARY KEY, book_id INTEGER NOT NULL "
                + "REFERENCES books(id) ON DELETE RESTRICT, book_code TEXT NOT NULL, "
                + "book_title TEXT NOT NULL, borrower TEXT NOT NULL, issued_on TEXT NOT NULL, "
                + "due_on TEXT NOT NULL, returned_on TEXT, CHECK(due_on >= issued_on))");
        db.execSQL("CREATE INDEX loans_by_book ON loans(book_id, returned_on)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported database upgrade from " + oldVersion + " to " + newVersion);
    }

    List<Book> books() {
        List<Book> books = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery(BOOKS + " ORDER BY title COLLATE NOCASE, code", null)) {
            while (rows.moveToNext()) {
                books.add(readBook(rows));
            }
        }
        return books;
    }

    List<Loan> loans(boolean returned) {
        String order = returned ? "IS NOT NULL ORDER BY returned_on DESC, id DESC"
                : "IS NULL ORDER BY due_on, id DESC";
        List<Loan> loans = new ArrayList<>();
        try (Cursor rows = getReadableDatabase().rawQuery("SELECT id, book_code, book_title, "
                + "borrower, issued_on, due_on, returned_on FROM loans WHERE returned_on " + order, null)) {
            while (rows.moveToNext()) {
                loans.add(new Loan(rows.getLong(0), rows.getString(1), rows.getString(2), rows.getString(3),
                        LocalDate.parse(rows.getString(4)), LocalDate.parse(rows.getString(5)),
                        rows.isNull(6) ? null : LocalDate.parse(rows.getString(6))));
            }
        }
        return loans;
    }

    void saveBook(long id, String codeInput, String titleInput, String authorInput, int copies)
            throws ValidationException {
        String code = codeInput.trim().toUpperCase(Locale.ROOT);
        String title = titleInput.trim();
        String author = authorInput.trim();
        if (!code.matches("[A-Z0-9][A-Z0-9-]{0,23}")) {
            throw new ValidationException("Use 1–24 letters, digits, or hyphens for the book code.");
        }
        if (title.isEmpty() || author.isEmpty()) {
            throw new ValidationException("Enter the title and author.");
        }
        if (copies < 1 || copies > 999) {
            throw new ValidationException("Enter between 1 and 999 copies.");
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues values = bookValues(code, title, author, copies);
            if (id == 0) {
                db.insertOrThrow("books", null, values);
            } else {
                Book book = requireBook(db, id);
                if (copies < book.onLoan()) {
                    throw new ValidationException("There are already " + book.onLoan() + " copies on loan.");
                }
                db.update("books", values, "id = ?", args(id));
            }
            db.setTransactionSuccessful();
        } catch (SQLiteConstraintException duplicateCode) {
            throw new ValidationException("That book code is already in use.");
        } finally {
            db.endTransaction();
        }
    }

    void deleteBook(long id) throws ValidationException {
        try {
            if (getWritableDatabase().delete("books", "id = ?", args(id)) == 0) {
                throw new ValidationException("This book is no longer in the catalog.");
            }
        } catch (SQLiteConstraintException hasLoans) {
            throw new ValidationException("This book is linked to a loan and must stay in the catalog.");
        }
    }

    void issue(long bookId, String borrowerInput, LocalDate issued) throws ValidationException {
        String borrower = borrowerInput.trim();
        if (borrower.isEmpty()) {
            throw new ValidationException("Enter the borrower's name or member ID.");
        }

        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            Book book = requireBook(db, bookId);
            if (book.available() == 0) {
                throw new ValidationException("All copies of this book are on loan.");
            }
            ContentValues values = new ContentValues();
            values.put("book_id", book.id());
            values.put("book_code", book.code());
            values.put("book_title", book.title());
            values.put("borrower", borrower);
            values.put("issued_on", issued.toString());
            values.put("due_on", issued.plusDays(LOAN_DAYS).toString());
            db.insertOrThrow("loans", null, values);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    void returnBook(long id, LocalDate returned) throws ValidationException {
        ContentValues values = new ContentValues();
        values.put("returned_on", returned.toString());
        if (getWritableDatabase().update("loans", values, "id = ? AND returned_on IS NULL", args(id)) == 0) {
            throw new ValidationException("This loan has already been closed.");
        }
    }

    void loadSamples() {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try (Cursor rows = db.rawQuery("SELECT 1 FROM books LIMIT 1", null)) {
            if (!rows.moveToFirst()) {
                db.insertOrThrow("books", null, bookValues("BK-101", "The Hobbit", "J. R. R. Tolkien", 2));
                db.insertOrThrow("books", null, bookValues("BK-102", "Pride and Prejudice", "Jane Austen", 1));
                db.insertOrThrow("books", null, bookValues("BK-103", "The Time Machine", "H. G. Wells", 3));
                db.insertOrThrow("books", null, bookValues("BK-104", "A Brief History of Time", "Stephen Hawking", 1));
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private Book requireBook(SQLiteDatabase db, long id) throws ValidationException {
        try (Cursor rows = db.rawQuery(BOOKS + " WHERE b.id = ?", args(id))) {
            if (!rows.moveToFirst()) {
                throw new ValidationException("This book is no longer in the catalog.");
            }
            return readBook(rows);
        }
    }

    private static Book readBook(Cursor rows) {
        return new Book(rows.getLong(0), rows.getString(1), rows.getString(2), rows.getString(3),
                rows.getInt(4), rows.getInt(5));
    }

    private static ContentValues bookValues(String code, String title, String author, int copies) {
        ContentValues values = new ContentValues();
        values.put("code", code);
        values.put("title", title);
        values.put("author", author);
        values.put("copies", copies);
        return values;
    }

    private static String[] args(long id) {
        return new String[]{Long.toString(id)};
    }
}
