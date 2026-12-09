package app.classic;

/** One row of a MenuScreen: a label and what the centre button does with it. */
final class Item {
    interface Target { Screen make(); }
    interface Value { String get(); }

    final String label;
    Target target;          // centre pushes target.make() (a null result pushes nothing)
    Runnable action;        // or: centre runs it and stays on the menu
    Value value;            // right-aligned text instead of the chevron, read at every draw

    private Item(String label) { this.label = label; }

    static Item opens(String label, Target t) {
        Item i = new Item(label);
        i.target = t;
        return i;
    }

    static Item does(String label, Runnable r) {
        Item i = new Item(label);
        i.action = r;
        return i;
    }

    Item value(Value v) { value = v; return this; }
}
