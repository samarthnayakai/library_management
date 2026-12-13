package com.librarymanagement;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.database.sqlite.SQLiteException;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.librarymanagement.LibraryDatabase.Book;
import com.librarymanagement.LibraryDatabase.Loan;
import com.librarymanagement.LibraryDatabase.ValidationException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class MainActivity extends Activity {
    private static final int NAVY = 0xff172740;
    private static final int PAPER = 0xfff4f6fa;
    private static final int INK = 0xff18263b;
    private static final int MUTED = 0xff4c5e74;
    private static final int BORDER = 0xffd6deea;
    private static final int TEAL = 0xff205b50;
    private static final int MINT = 0xffdcefe8;
    private static final int BLUE = 0xffe5edf8;
    private static final int RED = 0xff912f2d;
    private static final int PEACH = 0xfffae8e4;
    private static final int WHITE = Color.WHITE;
    private static final int WORDS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS;
    private static final String[] TABS = {"Books", "Loans", "History"};
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);

    private LibraryDatabase database;
    private LinearLayout header;
    private LinearLayout tabs;
    private ScrollView scroll;
    private LinearLayout content;
    private int tab;
    private String query = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        database = new LibraryDatabase(this);
        if (state != null) {
            tab = state.getInt("tab");
            query = state.getString("query", "");
        }

        LinearLayout root = column();
        root.setBackgroundColor(PAPER);
        header = column();
        header.setBackgroundColor(NAVY);
        header.setPadding(dp(20), dp(15), dp(20), dp(15));
        TextView name = label(getString(R.string.app_name), 26, WHITE, true);
        markHeading(name);
        header.addView(name);
        root.addView(header);

        tabs = row();
        tabs.setBackgroundColor(WHITE);
        tabs.setPadding(dp(14), dp(6), dp(14), dp(6));
        root.addView(tabs);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = column();
        content.setPadding(dp(18), dp(18), dp(18), dp(20));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                int bottom = Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom);
                root.setPadding(bars.left, 0, bars.right, bottom);
                header.setPadding(dp(20), dp(15) + bars.top, dp(20), dp(15));
                return WindowInsets.CONSUMED;
            });
        }

        setContentView(root);
        showTab(tab);
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
        state.putString("query", query);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tab == 1) {
            showTab(tab);
        }
    }

    @Override
    protected void onDestroy() {
        database.close();
        super.onDestroy();
    }

    private void showTab(int selected) {
        tab = selected;
        tabs.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            int destination = i;
            boolean active = selected == i;
            Button button = action(TABS[i], active ? NAVY : WHITE, active ? WHITE : MUTED,
                    () -> showTab(destination));
            button.setSelected(active);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            params.setMargins(dp(4), 0, dp(4), 0);
            tabs.addView(button, params);
        }
        content.removeAllViews();
        content.setFocusableInTouchMode(true);
        content.requestFocus();
        scroll.scrollTo(0, 0);
        try {
            if (tab == 0) {
                showBooks();
            } else {
                showLoans(tab == 2);
            }
        } catch (SQLiteException error) {
            content.removeAllViews();
            empty(content, "Could not open the library", "Try opening this tab again.");
        }
    }

    private void showBooks() {
        List<Book> books = database.books();
        heading("Book catalog");
        summary(books.size(), "Titles", books.stream().mapToLong(Book::available).sum(), "Copies available");

        Button add = action("Add book", TEAL, WHITE, () -> editBook(null));
        append(content, add, 14);
        if (books.isEmpty()) {
            empty(content, "No books yet", "Add a book or load sample books to try checkout.");
            append(content, action("Load sample books", BLUE, NAVY,
                    () -> complete(database::loadSamples, 0, "Sample books added")), 10);
            return;
        }

        EditText search = field("Search title, author, or code", query, InputType.TYPE_CLASS_TEXT, 120);
        search.setSingleLine(true);
        search.setBackground(surface(WHITE, BORDER, 10));
        search.setPadding(dp(12), dp(12), dp(12), dp(12));
        append(content, search, 12);

        LinearLayout results = column();
        content.addView(results);
        renderBooks(results, books);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = s.toString();
                renderBooks(results, books);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    private void renderBooks(LinearLayout results, List<Book> books) {
        String filter = query.trim().toLowerCase(Locale.ROOT);
        List<Book> matching = books.stream().filter(book -> contains(book.title(), filter)
                || contains(book.author(), filter) || contains(book.code(), filter)).collect(Collectors.toList());
        results.removeAllViews();
        if (matching.isEmpty()) {
            empty(results, "No matching books", "Try another title, author, or book code.");
        }
        for (Book book : matching) {
            LinearLayout card = card(results);
            badge(card, book.available() + " of " + book.copies() + " available",
                    book.available() > 0 ? MINT : PEACH, book.available() > 0 ? TEAL : RED);
            append(card, label(book.title(), 20, INK, true), 8);
            append(card, label(book.author() + "  ·  " + book.code(), 14, MUTED, false), 4);
            LinearLayout buttons = row();
            Button issue = action("Check out", TEAL, WHITE, () -> issueBook(book));
            issue.setEnabled(book.available() > 0);
            if (!issue.isEnabled()) {
                issue.setAlpha(0.45f);
            }
            weighted(buttons, issue, 8);
            weighted(buttons, action("Edit book", BLUE, NAVY, () -> editBook(book)), 0);
            append(card, buttons, 12);
        }
    }

    private void showLoans(boolean history) {
        List<Loan> loans = database.loans(history);
        LocalDate today = LocalDate.now();
        heading(history ? "Return history" : "Active loans");
        if (!history) {
            summary(loans.size(), "On loan", loans.stream().filter(loan -> loan.overdue(today)).count(), "Overdue");
        }
        if (loans.isEmpty()) {
            empty(content, history ? "No returned books yet" : "No active loans", history
                    ? "Completed loans appear here after you record a return."
                    : "Select Check out on a book in the catalog to start a loan.");
        }
        for (Loan loan : loans) {
            LinearLayout card = card(content);
            if (history) {
                badge(card, "Returned", MINT, TEAL);
            } else if (loan.overdue(today)) {
                badge(card, "Overdue", PEACH, RED);
            } else if (loan.due().equals(today)) {
                badge(card, "Due today", BLUE, NAVY);
            }
            append(card, label(loan.bookTitle(), 20, INK, true), 6);
            append(card, label(loan.bookCode() + "  ·  " + loan.borrower(), 14, MUTED, false), 4);
            append(card, label("Issued " + loan.issued().format(DATE) + "  ·  Due " + loan.due().format(DATE),
                    14, MUTED, false), 10);
            if (history) {
                append(card, label("Returned " + loan.returned().format(DATE), 14, TEAL, true), 5);
            } else {
                append(card, action("Record return", TEAL, WHITE, () -> returnBook(loan)), 12);
            }
        }
    }

    private void editBook(Book book) {
        LinearLayout form = form();
        EditText title = formField(form, "Title", book == null ? "" : book.title(), WORDS, 120);
        EditText author = formField(form, "Author", book == null ? "" : book.author(), WORDS, 100);
        EditText code = formField(form, "Book code", book == null ? "" : book.code(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, 24);
        EditText copies = formField(form, "Total copies", book == null ? "1" : String.valueOf(book.copies()),
                InputType.TYPE_CLASS_NUMBER, 3);

        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(book == null ? "Add book" : "Edit book")
                .setView(formScroll(form)).setNegativeButton("Cancel", null).setPositiveButton("Save", null);
        if (book != null) {
            builder.setNeutralButton("Delete", (dialog, which) -> new AlertDialog.Builder(this)
                    .setTitle("Delete book?").setMessage(book.title())
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete", (confirm, choice) ->
                            complete(() -> database.deleteBook(book.id()), 0, "Book deleted")).show());
        }
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            int count;
            try {
                count = Integer.parseInt(value(copies));
            } catch (NumberFormatException invalid) {
                copies.setError("Enter a whole number from 1 to 999.");
                return;
            }
            if (complete(() -> database.saveBook(book == null ? 0 : book.id(), value(code), value(title),
                    value(author), count), 0, "Book saved")) {
                dialog.dismiss();
            }
        });
    }

    private void issueBook(Book book) {
        LinearLayout form = form();
        form.addView(label(book.title(), 18, INK, true));
        append(form, label("Loan period: " + LibraryDatabase.LOAN_DAYS + " days", 14, MUTED, false), 6);
        EditText borrower = formField(form, "Borrower name or member ID", "", WORDS, 100);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Check out book")
                .setView(formScroll(form)).setNegativeButton("Cancel", null).setPositiveButton("Check out", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (value(borrower).isEmpty()) {
                borrower.setError("Enter the borrower's name or member ID.");
                return;
            }
            if (complete(() -> database.issue(book.id(), value(borrower), LocalDate.now()), 1, "Book checked out")) {
                dialog.dismiss();
            }
        });
    }

    private void returnBook(Loan loan) {
        new AlertDialog.Builder(this).setTitle("Record book return?")
                .setMessage(loan.bookTitle() + "  ·  " + loan.borrower()).setNegativeButton("Cancel", null)
                .setPositiveButton("Return book", (dialog, which) ->
                        complete(() -> database.returnBook(loan.id(), LocalDate.now()), 1, "Return recorded"))
                .show();
    }

    private boolean complete(Change change, int destination, String success) {
        try {
            change.run();
        } catch (ValidationException invalid) {
            toast(invalid.getMessage());
            return false;
        } catch (SQLiteException error) {
            toast("Could not save the change. Please try again.");
            return false;
        }
        showTab(destination);
        toast(success);
        return true;
    }

    @FunctionalInterface
    private interface Change {
        void run() throws ValidationException;
    }

    private void heading(String text) {
        TextView heading = label(text, 24, INK, true);
        markHeading(heading);
        content.addView(heading);
    }

    private void markHeading(TextView view) {
        if (Build.VERSION.SDK_INT >= 28) {
            view.setAccessibilityHeading(true);
        }
    }

    private void summary(long first, String firstLabel, long second, String secondLabel) {
        LinearLayout stats = row();
        weighted(stats, metric(first, firstLabel), 10);
        weighted(stats, metric(second, secondLabel), 0);
        append(content, stats, 12);
    }

    private LinearLayout metric(long count, String name) {
        LinearLayout metric = column();
        metric.setBackground(surface(BLUE, Color.TRANSPARENT, 12));
        metric.setPadding(dp(14), dp(10), dp(14), dp(10));
        metric.addView(label(Long.toString(count), 24, NAVY, true));
        metric.addView(label(name, 14, MUTED, false));
        return metric;
    }

    private void empty(LinearLayout list, String title, String message) {
        LinearLayout card = card(list);
        card.addView(label(title, 18, INK, true));
        append(card, label(message, 15, MUTED, false), 4);
    }

    private LinearLayout card(LinearLayout list) {
        LinearLayout card = column();
        card.setBackground(surface(WHITE, BORDER, 14));
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        append(list, card, 10);
        return card;
    }

    private void badge(LinearLayout parent, String text, int background, int foreground) {
        TextView badge = label(text, 13, foreground, true);
        badge.setBackground(surface(background, Color.TRANSPARENT, 8));
        badge.setPadding(dp(9), dp(4), dp(9), dp(4));
        parent.addView(badge, new LinearLayout.LayoutParams(-2, -2));
    }

    private LinearLayout form() {
        LinearLayout form = column();
        form.setFocusableInTouchMode(true);
        form.setPadding(dp(24), dp(10), dp(24), dp(12));
        return form;
    }

    private ScrollView formScroll(LinearLayout form) {
        ScrollView container = new ScrollView(this);
        container.addView(form);
        return container;
    }

    private EditText formField(LinearLayout parent, String name, String value, int input, int length) {
        EditText field = field(name, value, input, length);
        field.setId(View.generateViewId());
        TextView caption = label(name, 13, MUTED, true);
        caption.setLabelFor(field.getId());
        append(parent, caption, 10);
        parent.addView(field);
        return field;
    }

    private EditText field(String hint, String value, int input, int length) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(input);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        field.setTextSize(16);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setHint(hint);
        field.setText(value);
        return field;
    }

    private Button action(String text, int background, int foreground, Runnable click) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(foreground);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8), dp(6), dp(8), dp(6));
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000),
                surface(background, Color.TRANSPARENT, 9), null));
        button.setOnClickListener(view -> click.run());
        return button;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) {
            label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }
        return label;
    }

    private GradientDrawable surface(int color, int border, int corner) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(corner));
        if (border != Color.TRANSPARENT) {
            shape.setStroke(dp(1), border);
        }
        return shape;
    }

    private void append(LinearLayout parent, View view, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(top);
        parent.addView(view, params);
    }

    private void weighted(LinearLayout parent, View view, int end) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginEnd(dp(end));
        parent.addView(view, params);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String value(EditText field) {
        return field.getText().toString().trim();
    }

    private static boolean contains(String text, String filter) {
        return text.toLowerCase(Locale.ROOT).contains(filter);
    }
}
