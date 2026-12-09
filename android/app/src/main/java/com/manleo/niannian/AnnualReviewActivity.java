package com.manleo.niannian;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class AnnualReviewActivity extends Activity {
    private static final int SAVE_CARD = 51;
    private static final int PAGE_SIZE = 12;
    private BirthdayDatabase database;
    private AnnualReview.Data snapshot;
    private int currentYear;
    private int selectedYear;
    private int selectedMonth;
    private int giftFilter;
    private int giftLimit = PAGE_SIZE;
    private boolean amounts = true;
    private boolean preview;
    private boolean showAmount;
    private boolean showNames;
    private AnnualCardContent pendingCard;
    private int reportOffset;
    private int loadGeneration;
    private ScrollView reportScroll;
    private View giftSection;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        NiannianUi.styleWindow(this);
        database = new BirthdayDatabase(this);
        currentYear = LocalDate.now(ReminderPlan.CHINA_ZONE).getYear();
        selectedYear = currentYear;
        if (state != null) {
            selectedYear = state.getInt("year", currentYear);
            selectedMonth = state.getInt("month");
            giftFilter = state.getInt("giftFilter");
            giftLimit = state.getInt("giftLimit", PAGE_SIZE);
            amounts = state.getBoolean("amounts", true);
            preview = state.getBoolean("preview");
            showAmount = state.getBoolean("showAmount");
            showNames = state.getBoolean("showNames");
            reportOffset = state.getInt("offset");
            Bundle card = state.getBundle("pendingCard");
            if (card != null) {
                pendingCard = new AnnualCardContent(card.getInt("year"), card.getInt("gifts"), card.getInt("notes"),
                        card.getInt("recipients"), card.getString("amount"), card.getString("names"));
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::goBack);
        }
        LinearLayout screen = screen("年度心意", null, null);
        screen.addView(text("正在读取本地记录…", 14, false, R.color.muted), space(16));
        setContentView(screen);
    }

    @Override
    protected void onResume() {
        super.onResume();
        currentYear = LocalDate.now(ReminderPlan.CHINA_ZONE).getYear();
        int generation = ++loadGeneration;
        new Thread(() -> {
            try (BirthdayDatabase reader = new BirthdayDatabase(this)) {
                AnnualReview.Data data = reader.annualReview();
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || generation != loadGeneration) return;
                    snapshot = data;
                    if (!data.years(currentYear).contains(selectedYear)) {
                        selectedYear = currentYear;
                        reportOffset = 0;
                        giftFilter = AnnualReview.ALL_MONTHS;
                        selectedMonth = 0;
                    }
                    if (preview) showCard();
                    else showReport(true);
                });
            } catch (RuntimeException error) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || generation != loadGeneration) return;
                    LinearLayout screen = screen("年度心意", null, null);
                    screen.addView(text("暂时无法读取年度记录，请返回后重试。", 15, false, R.color.muted), space(16));
                    setContentView(screen);
                });
            }
        }, "annual-review").start();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (reportScroll != null) reportOffset = reportScroll.getScrollY();
        state.putInt("year", selectedYear);
        state.putInt("month", selectedMonth);
        state.putInt("giftFilter", giftFilter);
        state.putInt("giftLimit", giftLimit);
        state.putBoolean("amounts", amounts);
        state.putBoolean("preview", preview);
        state.putBoolean("showAmount", showAmount);
        state.putBoolean("showNames", showNames);
        state.putInt("offset", reportOffset);
        if (pendingCard != null) {
            Bundle card = new Bundle();
            card.putInt("year", pendingCard.year());
            card.putInt("gifts", pendingCard.gifts());
            card.putInt("notes", pendingCard.notes());
            card.putInt("recipients", pendingCard.recipients());
            card.putString("amount", pendingCard.amount());
            card.putString("names", pendingCard.names());
            state.putBundle("pendingCard", card);
        }
    }

    @Override
    protected void onDestroy() {
        database.close();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { goBack(); }

    private void goBack() {
        if (preview && snapshot != null) {
            preview = false;
            showReport(true);
        } else {
            finish();
        }
    }

    private void showReport(boolean keepOffset) {
        if (reportScroll != null) reportOffset = reportScroll.getScrollY();
        if (!keepOffset) reportOffset = 0;
        AnnualReview.Year year = snapshot.forYear(selectedYear);
        LinearLayout screen = screen("年度心意", year.value() + " 年 ▾", this::chooseYear);
        reportScroll = new ScrollView(this);
        reportScroll.setClipToPadding(false);
        LinearLayout content = content();
        reportScroll.addView(content);
        addOverview(content, year);
        giftSection = null;
        if (year.totals().count() > 0) {
            addTrend(content, year);
            addGroups(content, year);
            addGifts(content, year);
        }
        screen.addView(reportScroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        setContentView(screen);
        ScrollView target = reportScroll;
        int offset = reportOffset;
        target.post(() -> target.scrollTo(0, offset));
    }

    private void chooseYear() {
        List<Integer> years = snapshot.years(currentYear);
        String[] labels = years.stream().map(year -> year + " 年").toArray(String[]::new);
        showDialog(new AlertDialog.Builder(this).setTitle("选择年度")
                .setSingleChoiceItems(labels, years.indexOf(selectedYear), (dialog, index) -> {
                    selectedYear = years.get(index);
                    selectedMonth = 0;
                    giftFilter = AnnualReview.ALL_MONTHS;
                    giftLimit = PAGE_SIZE;
                    dialog.dismiss();
                    showReport(false);
                }).setNegativeButton("取消", null).create());
    }

    private void addOverview(LinearLayout parent, AnnualReview.Year year) {
        LinearLayout card = panel(parent, "这一年的记录");
        if (year.isEmpty()) card.addView(caption("今年的故事，正在慢慢积累。"), space(12));
        addMetrics(card, "送出的礼物", year.totals().count(), "涉及的亲友", year.recipients().size());
        addMetrics(card, "新增礼物灵感", year.ideas(), "留下的随手记", year.notes());
        card.addView(text(year.totals().money(), 24, true, R.color.brand), space(4));
        card.addView(caption("已记录礼物金额 · " + year.totals().missingPrice() + " 条礼物未填金额"), space(10));
        card.addView(caption("已知日期按实际送礼年份统计。未填日期按生日归属年份统计。"), space(6));
        card.addView(caption("现有祝福标记无法还原完整历史，年度概览仅展示可核对的记录。"), space(11));
        card.addView(button("年度回顾卡片", true, () -> {
            reportOffset = reportScroll.getScrollY();
            reportScroll = null;
            preview = true;
            showAmount = false;
            showNames = false;
            showCard();
        }), space(0));
    }

    private void addMetrics(LinearLayout parent, String first, int firstValue, String second, int secondValue) {
        LinearLayout row = new LinearLayout(this);
        row.addView(metric(first, firstValue), weighted());
        row.addView(metric(second, secondValue), weighted());
        parent.addView(row, space(12));
    }

    private LinearLayout metric(String label, int value) {
        LinearLayout cell = vertical();
        cell.addView(text(String.valueOf(value), 25, true, R.color.ink));
        cell.addView(caption(label));
        return cell;
    }

    private void addTrend(LinearLayout parent, AnnualReview.Year year) {
        LinearLayout card = panel(parent, "每月礼物趋势");
        LinearLayout controls = new LinearLayout(this);
        controls.addView(button("礼物金额", amounts, () -> setAmounts(true)), weighted());
        LinearLayout.LayoutParams right = weighted();
        right.setMarginStart(dp(8));
        controls.addView(button("礼物数量", !amounts, () -> setAmounts(false)), right);
        card.addView(controls, space(10));
        BigInteger peak = BigInteger.ZERO;
        for (AnnualReview.Totals totals : year.months()) peak = peak.max(value(totals));
        LinearLayout chart = new LinearLayout(this);
        for (int month = 1; month <= 12; month++) {
            AnnualReview.Totals totals = year.month(month);
            int chosen = month;
            LinearLayout column = vertical();
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            column.setBackground(NiannianUi.pressable(this,
                    getColor(selectedMonth == month ? R.color.brand_gentle : R.color.card), 7, 0, false));
            column.setContentDescription(month + " 月 · " + monthLabel(totals));
            column.setFocusable(true);
            column.setOnClickListener(view -> {
                selectedMonth = chosen;
                showReport(true);
            });
            FrameLayout track = new FrameLayout(this);
            column.addView(track, new LinearLayout.LayoutParams(MATCH_PARENT, dp(92)));
            if (value(totals).signum() > 0) {
                int barHeight = Math.max(dp(3), (int) Math.round(dp(78) * value(totals).doubleValue() / peak.doubleValue()));
                View bar = new View(this);
                bar.setBackground(NiannianUi.shape(this, getColor(selectedMonth == month ? R.color.brand : R.color.primary_fill), 4, 0));
                FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(dp(10), barHeight, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                barParams.bottomMargin = dp(5);
                track.addView(bar, barParams);
            }
            TextView label = text(String.valueOf(month), 11, selectedMonth == month, R.color.muted);
            label.setGravity(Gravity.CENTER);
            column.addView(label, new LinearLayout.LayoutParams(MATCH_PARENT, dp(28)));
            chart.addView(column, weighted());
        }
        card.addView(chart, space(8));
        if (selectedMonth == 0) card.addView(caption("点击月份查看明细。"), space(5));
        else {
            card.addView(text(selectedMonth + " 月 · " + monthLabel(year.month(selectedMonth)), 14, true, R.color.ink), space(5));
            if (year.month(selectedMonth).count() > 0) {
                card.addView(button("查看 " + selectedMonth + " 月的礼物", false, () -> selectGiftMonth(selectedMonth)), space(6));
            }
        }
        if (year.undated().count() > 0) {
            card.addView(caption("另有 " + year.undated().count() + " 条礼物日期未填，单列在礼物回顾中。"), space(2));
        }
    }

    private void setAmounts(boolean next) {
        if (amounts == next) return;
        amounts = next;
        showReport(true);
    }

    private String monthLabel(AnnualReview.Totals totals) {
        if (totals.count() == 0) return "无礼物记录";
        return totals.count() + " 份礼物 · " + totals.money()
                + (totals.missingPrice() == 0 ? "" : " · " + totals.missingPrice() + " 条未填金额");
    }

    private BigInteger value(AnnualReview.Totals totals) {
        return amounts ? totals.priceFen() : BigInteger.valueOf(totals.count());
    }

    private void addGroups(LinearLayout parent, AnnualReview.Year year) {
        LinearLayout card = panel(parent, "关系分组");
        card.addView(caption("按联系人当前分组汇总。条形按" + (amounts ? "已记录金额" : "礼物数量") + "显示。"), space(10));
        double total = value(year.totals()).doubleValue();
        for (AnnualReview.Group group : year.groups()) {
            card.addView(text(group.name(), 15, true, R.color.ink), space(2));
            card.addView(caption(monthLabel(group.totals())), space(5));
            FrameLayout track = new FrameLayout(this);
            track.setBackground(NiannianUi.shape(this, getColor(R.color.surface), 4, 0));
            double share = total == 0d ? 0d : value(group.totals()).doubleValue() / total;
            if (share > 0d) {
                View fill = new View(this);
                fill.setBackground(NiannianUi.shape(this, getColor(R.color.primary_fill), 4, 0));
                track.addView(fill, new FrameLayout.LayoutParams(0, MATCH_PARENT, Gravity.START));
                track.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    int width = Math.max(dp(2), (int) Math.round((right - left) * share));
                    if (fill.getLayoutParams().width != width) {
                        fill.getLayoutParams().width = width;
                        fill.requestLayout();
                    }
                });
            }
            card.addView(track, new LinearLayout.LayoutParams(MATCH_PARENT, dp(5)));
            card.addView(new View(this), new LinearLayout.LayoutParams(MATCH_PARENT, dp(14)));
        }
    }

    private void addGifts(LinearLayout parent, AnnualReview.Year year) {
        LinearLayout card = panel(parent, "年度礼物回顾");
        giftSection = card;
        card.addView(button(monthName(giftFilter) + " ▾", false, () -> chooseGiftMonth(year)), space(10));
        List<AnnualReview.Entry> entries = year.giftsIn(giftFilter);
        if (entries.isEmpty()) {
            card.addView(caption("这个月份还没有礼物记录。"), space(0));
            return;
        }
        int previousMonth = Integer.MIN_VALUE;
        int visible = Math.min(entries.size(), giftLimit);
        for (int index = 0; index < visible; index++) {
            AnnualReview.Entry entry = entries.get(index);
            if (entry.month() != previousMonth && giftFilter == AnnualReview.ALL_MONTHS) {
                card.addView(text(monthName(entry.month()), 13, true, R.color.brand), space(5));
            }
            previousMonth = entry.month();
            addGiftRow(card, entry);
        }
        if (visible < entries.size()) {
            card.addView(button("显示更多礼物", false, () -> {
                giftLimit += PAGE_SIZE;
                showReport(true);
            }), space(0));
        }
    }

    private void addGiftRow(LinearLayout card, AnnualReview.Entry entry) {
        BirthdayGift gift = entry.gift();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(50));
        row.setPadding(dp(11), dp(9), dp(11), dp(9));
        row.setBackground(NiannianUi.pressable(this, getColor(R.color.paper), 14, getColor(R.color.line), false));
        row.setFocusable(true);
        row.setOnClickListener(view -> showGift(entry));
        Bitmap image = picture(entry, true);
        if (image != null) {
            ImageView thumbnail = new ImageView(this);
            thumbnail.setImageBitmap(image);
            thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbnail.setBackground(NiannianUi.shape(this, getColor(R.color.surface), 10, 0));
            thumbnail.setClipToOutline(true);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(48), dp(48));
            size.setMarginEnd(dp(9));
            row.addView(thumbnail, size);
        }
        LinearLayout labels = vertical();
        TextView name = text(gift.name, 16, true, R.color.ink);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name, space(4));
        TextView byline = caption(entry.personName() + " · " + (gift.sentOn == null ? "日期未填" : gift.sentOn.toString()));
        byline.setMaxLines(2);
        byline.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(byline);
        row.addView(labels, weighted());
        row.setContentDescription("查看礼物 " + gift.name + "，" + byline.getText());
        card.addView(row, space(8));
    }

    private Bitmap picture(AnnualReview.Entry entry, boolean thumbnail) {
        return entry.photoIdeaId() == null ? null : StoredPhoto.preview(database.getIdeaPhoto(entry.photoIdeaId()), thumbnail);
    }

    private void chooseGiftMonth(AnnualReview.Year year) {
        List<Integer> months = new ArrayList<>();
        months.add(AnnualReview.ALL_MONTHS);
        for (int month = 12; month >= 1; month--) {
            if (year.month(month).count() > 0) months.add(month);
        }
        if (year.undated().count() > 0) months.add(AnnualReview.UNKNOWN_MONTH);
        String[] labels = months.stream().map(AnnualReviewActivity::monthName).toArray(String[]::new);
        showDialog(new AlertDialog.Builder(this).setTitle("筛选礼物回顾")
                .setSingleChoiceItems(labels, months.indexOf(giftFilter), (dialog, index) -> {
                    dialog.dismiss();
                    selectGiftMonth(months.get(index));
                }).setNegativeButton("取消", null).create());
    }

    private void selectGiftMonth(int month) {
        giftFilter = month;
        giftLimit = PAGE_SIZE;
        showReport(true);
        if (giftSection != null) {
            View section = giftSection;
            reportScroll.post(() -> reportScroll.scrollTo(0, section.getTop()));
        }
    }

    private static String monthName(int month) {
        if (month == AnnualReview.ALL_MONTHS) return "全部礼物";
        if (month == AnnualReview.UNKNOWN_MONTH) return "日期未填";
        return month + " 月";
    }

    private void showGift(AnnualReview.Entry entry) {
        BirthdayGift gift = entry.gift();
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = content();
        scroll.addView(content);
        Bitmap image = picture(entry, false);
        if (image != null) {
            ImageView photo = imageView(image, "礼物图片");
            photo.setMaxHeight(dp(180));
            content.addView(photo, space(12));
        }
        addFact(content, "收礼人", entry.personName());
        addFact(content, "实际送礼日期", gift.sentOn == null ? "日期未填" : gift.sentOn.toString());
        addFact(content, "生日归属", gift.year + " 年");
        addFact(content, "实付金额", gift.priceFen == null ? "金额未填" : "¥" + gift.priceYuan());
        addFact(content, "店铺或平台", gift.purchaseSource);
        if (!gift.productLink.isEmpty()) {
            TextView heading = caption("商品链接");
            content.addView(heading, space(3));
            TextView link = text("", 15, false, R.color.ink);
            link.setAutoLinkMask(Linkify.WEB_URLS);
            link.setText(gift.productLink);
            link.setTextIsSelectable(true);
            content.addView(link, space(10));
        }
        addFact(content, "备注", gift.notes);
        showDialog(new AlertDialog.Builder(this).setTitle(gift.name).setView(scroll)
                .setPositiveButton("查看亲友档案", (dialog, which) -> startActivity(MainActivity.profileIntent(this, gift.personId)))
                .setNegativeButton("关闭", null).create());
    }

    private void addFact(LinearLayout parent, String label, String value) {
        if (value.isEmpty()) return;
        parent.addView(caption(label), space(3));
        TextView detail = text(value, 15, false, R.color.ink);
        detail.setTextIsSelectable(true);
        parent.addView(detail, space(10));
    }

    private void showCard() {
        AnnualReview.Year year = snapshot.forYear(selectedYear);
        LinearLayout screen = screen("回顾卡片", null, null);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = content();
        scroll.addView(content);
        ImageView image = imageView(null, "年度回顾卡片预览");
        image.setMaxHeight(dp(500));
        content.addView(image, space(14));
        LinearLayout privacy = panel(content, "图片隐私");
        privacy.addView(caption("卡片默认只显示汇总。若主动勾选，才会加入金额或亲友姓名。生日日期始终省略。"), space(6));
        CheckBox amount = new CheckBox(this);
        amount.setText("显示已记录金额");
        amount.setChecked(showAmount);
        privacy.addView(amount);
        CheckBox names = new CheckBox(this);
        names.setText("显示亲友姓名");
        names.setChecked(showNames);
        names.setEnabled(!year.recipients().isEmpty());
        privacy.addView(names);
        Runnable render = () -> image.setImageBitmap(AnnualCard.render(AnnualCardContent.from(year, showAmount, showNames)));
        amount.setOnCheckedChangeListener((button, checked) -> {
            showAmount = checked;
            render.run();
        });
        names.setOnCheckedChangeListener((button, checked) -> {
            showNames = checked;
            render.run();
        });
        render.run();
        screen.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout.LayoutParams footer = space(12);
        footer.setMargins(dp(16), dp(6), dp(16), dp(12));
        screen.addView(button("保存为图片", true, () -> chooseCardDestination(year)), footer);
        setContentView(screen);
    }

    @SuppressWarnings("deprecation")
    private void chooseCardDestination(AnnualReview.Year year) {
        pendingCard = AnnualCardContent.from(year, showAmount, showNames);
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/png").putExtra(Intent.EXTRA_TITLE, "niannian-" + year.value() + ".png");
        try { startActivityForResult(intent, SAVE_CARD); }
        catch (ActivityNotFoundException error) {
            pendingCard = null;
            toast("没有可用的文件保存器");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SAVE_CARD) return;
        AnnualCardContent card = pendingCard;
        pendingCard = null;
        if (result != RESULT_OK || data == null || data.getData() == null || card == null) return;
        Uri uri = data.getData();
        new Thread(() -> {
            Bitmap bitmap = AnnualCard.render(card);
            try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null || !bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    throw new IOException("PNG");
                }
                runOnUiThread(() -> toast("回顾卡片已保存"));
            } catch (IOException | RuntimeException error) {
                runOnUiThread(() -> toast("无法保存卡片"));
            } finally {
                bitmap.recycle();
            }
        }, "annual-card").start();
    }

    private LinearLayout screen(String title, String action, Runnable command) {
        LinearLayout screen = vertical();
        screen.setFitsSystemWindows(true);
        screen.setBackgroundColor(getColor(R.color.paper));
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        Button back = button("‹", false, this::goBack);
        back.setContentDescription("返回");
        back.setPadding(0, 0, 0, 0);
        back.setTextSize(28);
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams heading = weighted();
        heading.setMargins(dp(10), 0, dp(8), 0);
        bar.addView(text(title, 22, true, R.color.ink), heading);
        if (action != null) bar.addView(button(action, false, command));
        screen.addView(bar, space(0));
        return screen;
    }

    private LinearLayout panel(LinearLayout parent, String title) {
        LinearLayout card = vertical();
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(NiannianUi.shape(this, getColor(R.color.card), 20, getColor(R.color.line)));
        card.addView(text(title, 17, true, R.color.ink), space(10));
        parent.addView(card, space(12));
        return card;
    }

    private LinearLayout content() {
        LinearLayout view = vertical();
        view.setPadding(dp(16), dp(4), dp(16), dp(12));
        return view;
    }

    private ImageView imageView(Bitmap bitmap, String label) {
        ImageView view = new ImageView(this);
        view.setImageBitmap(bitmap);
        view.setContentDescription(label);
        view.setAdjustViewBounds(true);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return view;
    }

    private void showDialog(AlertDialog dialog) {
        dialog.show();
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(NiannianUi.shape(this, getColor(R.color.paper), 24, 0));
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (positive != null && positive.getVisibility() == View.VISIBLE) NiannianUi.styleButton(positive, true);
        if (negative != null && negative.getVisibility() == View.VISIBLE) NiannianUi.styleButton(negative, false);
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private int dp(int value) { return NiannianUi.dp(this, value); }
    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }
    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1); }
    private LinearLayout.LayoutParams space(int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.bottomMargin = dp(bottom);
        return params;
    }
    private TextView caption(String value) {
        TextView view = text(value, 13, false, R.color.muted);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }
    private TextView text(String value, int size, boolean bold, int color) {
        return NiannianUi.text(this, value, size, bold, color);
    }
    private Button button(String label, boolean primary, Runnable action) {
        Button button = NiannianUi.button(this, label, primary);
        button.setOnClickListener(view -> action.run());
        return button;
    }
}
