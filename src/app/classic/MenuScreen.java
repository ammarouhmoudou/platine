package app.classic;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;

/** A list whose rows are Items: label on the left; a chevron on the selected row, or the item's value. */
class MenuScreen extends ListScreen {
    final List<Item> items = new ArrayList<Item>();

    MenuScreen(ClassicView v, String title, boolean split, Item... rows) {
        super(v, title, split, 0);
        for (Item i : rows) items.add(i);
    }

    /** A menu with room kept under its rows (foot = ListScreen.FOOT for the standard footer). */
    MenuScreen(ClassicView v, String title, boolean split, float foot) { super(v, title, split, foot); }

    MenuScreen add(Item i) { items.add(i); return this; }

    int count() { return items.size(); }

    /** Label of the highlighted row, "" when the menu is empty. */
    String selected() { return sel < 0 || sel >= items.size() ? "" : items.get(sel).label; }

    void row(Canvas c, int i, float y, float w, boolean on) {
        Theme th = th();
        Item it = items.get(i);
        float right = w - Theme.PAD_R;
        String val = it.value == null ? null : it.value.get();
        if (val != null) {
            Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.dim);
            float vw = p.measureText(val);
            c.drawText(val, right - vw, ClassicView.mid(p, y, Theme.ROW_H), p);
            right -= vw + 12;
        } else if (on && it.target != null) {
            v.chevron(c, right - 3 - 4.5f, y + Theme.ROW_H / 2f, th.selText());
            right -= 9 + 3 + 8;
        }
        Paint p = v.type(Theme.REGULAR, Theme.T_ROW, on ? th.selText() : th.fg);
        c.drawText(ClassicView.ellipsize(it.label, p, right - Theme.PAD_L), Theme.PAD_L, ClassicView.mid(p, y, Theme.ROW_H), p);
    }

    Screen open() {
        if (sel < 0 || sel >= items.size()) return null;       // rows were removed since the last scroll()
        Item it = items.get(sel);
        if (it.action != null) { it.action.run(); return null; }
        return it.target == null ? null : it.target.make();
    }
}
