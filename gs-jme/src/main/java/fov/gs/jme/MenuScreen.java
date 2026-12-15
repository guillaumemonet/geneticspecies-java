package fov.gs.jme;

import com.jme3.input.KeyInput;
import com.jme3.scene.Node;
import fov.gs.data.GameMenus;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ecrans de menu du jeu (textes de l'executable, {@link GameMenus}) sur le fond des menus :
 * lignes centrees, element choisi dans une autre couleur. Haut / bas pour choisir, gauche /
 * droite (ou Entree) pour changer un reglage, Entree pour valider, Echap pour revenir.
 * Les consequences des choix sont laissees a {@link Actions}.
 */
final class MenuScreen {

    /** Ce que font les choix. */
    interface Actions {
        /** Element choisi ; renvoie l'ecran a ouvrir (numero de la table), -1 pour rester, -2 pour revenir. */
        int item(GameMenus.Page page, String item);

        /** Nouvelle valeur d'un reglage (index dans ses valeurs). */
        void option(String label, int choice, String value);

        /** Valeur actuelle d'un reglage (index), ou -1 si inconnue. */
        int optionValue(String label, List<String> choices);

        /** Saisie validee (code de niveau, mot de passe) ; meme convention que {@link #item}. */
        int input(GameMenus.Page page, String text);

        /** Nom de la touche affectee a la commande du libelle. */
        String keyName(String label);

        /** Nouvelle touche (code jME) pour la commande du libelle. */
        void rebind(String label, int keyCode);

        /** Le menu se ferme. */
        void closed();

        /** Un ecran s'affiche (ecran 34 : plan de la station dessous). */
        default void shown(GameMenus.Page page) {
        }

        /** Le curseur change d'element ($5A724). */
        default void moved() {
        }

        /** Un element est valide ($5A76C). */
        default void validated() {
        }
    }

    /** Entree selectionnable d'un ecran. */
    private record Entry(GameMenus.Line line, int lineIndex) {
    }

    private final GameMenus menus;
    private final GlyphPainter painter;
    private final Actions actions;
    private final Node node = new Node("menu");
    private final int screenW;
    private final int screenH;
    private final Deque<Integer> stack = new ArrayDeque<>();
    private final Map<String, Integer> values = new HashMap<>();
    private GameMenus.Page page;
    private List<Entry> entries = new ArrayList<>();
    private int selected;
    private final StringBuilder input = new StringBuilder();
    private boolean waitingKey;
    private int normalTable = 1;
    /** Mode 24 bits : lettres ajoutees a l'ecran ($5A986) au lieu de passer par la table. */
    private boolean additiveText;

    void setAdditiveText(boolean on) {
        additiveText = on;
        if (page != null) {
            render();
        }
    }
    /**
     * Pave du curseur ($5AB26), pose a la position de la plume ($5ABE8) : pendant l'ecriture
     * juste apres le dernier caractere ecrit, ensuite apres le texte de l'element choisi
     * (positions relevees a l'ecriture, $5ABF8 ; $5A71C). T[0x50] de la table +0x34, en
     * alpha premultiplie.
     */
    private com.jme3.math.ColorRGBA cursor = new com.jme3.math.ColorRGBA(0.3f, 0.3f, 0.3f, 0.3f);
    private com.jme3.asset.AssetManager assets;
    /** Alpha de couleur reserve : pave ajoute a l'ecran (mode 24 bits) au lieu d'etre melange. */
    static final float ADDITIVE = -1f;

    MenuScreen(GameMenus menus, GlyphPainter painter, Actions actions, int screenW, int screenH) {
        this.menus = menus;
        this.painter = painter;
        this.actions = actions;
        this.screenW = screenW;
        this.screenH = screenH;
        node.setLocalTranslation(0, 0, 4);
    }

    Node node() {
        return node;
    }

    boolean isOpen() {
        return page != null;
    }

    /**
     * Couleurs : table des textes (LevelNN.Alpha) et pave du curseur pose apres le texte
     * de l'element choisi ($5AAA8 : table +0x34, ligne 0x50 de $56948).
     */
    void setTables(int normal, com.jme3.math.ColorRGBA cursorColor, com.jme3.asset.AssetManager assetManager) {
        normalTable = normal;
        cursor = cursorColor;
        assets = assetManager;
        if (page != null) {
            render();
        }
    }

    /** Ouvre l'ecran {@code index} de la table du jeu, par-dessus le jeu. */
    void open(int index) {
        stack.clear();
        show(index);
    }

    void close() {
        page = null;
        stack.clear();
        node.detachAllChildren();
        actions.closed();
    }

    private void show(int index) {
        GameMenus.Page p = menus.anyPage(index);
        if (p == null) {
            close();
            return;
        }
        if (page != null) {
            stack.push(page.index());
        }
        page = p;
        input.setLength(0);
        waitingKey = false;
        entries = new ArrayList<>();
        for (int i = 0; i < p.lines().size(); i++) {
            GameMenus.Line l = p.lines().get(i);
            if (l.kind() != GameMenus.Kind.TEXT) {
                entries.add(new Entry(l, i));
            }
        }
        // a la fin de l'ecriture le jeu choisit le dernier element ($5A6B8)
        selected = Math.max(0, entries.size() - 1);
        typed = 0;
        render();
        actions.shown(p);
    }

    /** Revient a l'ecran precedent, ou ferme. */
    void back() {
        if (stack.isEmpty()) {
            close();
            return;
        }
        int prev = stack.pop();
        page = null;                                  // show() n'empile pas l'ecran quitte
        show(prev);
    }

    /** Ouvre un ecran par-dessus l'ecran courant (sous-menu). */
    void push(int index) {
        show(index);
    }

    // ------------------------------------------------------------------ clavier

    /** Touche (code jME) et caractere tape ; vrai si le menu l'a prise. */
    boolean key(int code, char ch) {
        if (page == null) {
            return false;
        }
        if (waitingKey) {
            waitingKey = false;
            if (code != KeyInput.KEY_ESCAPE) {
                actions.rebind(current().line().text(), code);
            }
            render();
            return true;
        }
        Entry e = entries.isEmpty() ? null : current();
        switch (code) {
            case KeyInput.KEY_UP, KeyInput.KEY_W, KeyInput.KEY_Z -> move(-1);
            case KeyInput.KEY_DOWN, KeyInput.KEY_S -> move(1);
            case KeyInput.KEY_LEFT -> cycle(e, -1);
            case KeyInput.KEY_RIGHT -> cycle(e, 1);
            case KeyInput.KEY_ESCAPE -> back();
            case KeyInput.KEY_RETURN, KeyInput.KEY_NUMPADENTER, KeyInput.KEY_SPACE -> activate(e);
            case KeyInput.KEY_BACK -> {
                if (e != null && e.line().kind() == GameMenus.Kind.INPUT && !input.isEmpty()) {
                    input.setLength(input.length() - 1);
                    render();
                }
            }
            default -> {
                if (e != null && e.line().kind() == GameMenus.Kind.INPUT && Character.isLetterOrDigit(ch)
                        && input.length() < 12) {
                    input.append(Character.toLowerCase(ch));
                    render();
                }
            }
        }
        return true;
    }

    private Entry current() {
        return entries.get(Math.max(0, Math.min(selected, entries.size() - 1)));
    }

    private void move(int step) {
        if (entries.isEmpty()) {
            return;
        }
        selected = Math.floorMod(selected + step, entries.size());
        actions.moved();
        render();
    }

    private void cycle(Entry e, int step) {
        if (e == null || e.line().kind() != GameMenus.Kind.OPTION || e.line().choices().isEmpty()) {
            return;
        }
        List<String> c = e.line().choices();
        int v = Math.floorMod(valueOf(e.line()) + step, c.size());
        values.put(e.line().text(), v);
        actions.option(e.line().text(), v, c.get(v));
        render();
    }

    private int valueOf(GameMenus.Line l) {
        Integer v = values.get(l.text());
        if (v == null) {
            v = Math.max(0, actions.optionValue(l.text(), l.choices()));
            values.put(l.text(), v);
        }
        return v;
    }

    private void activate(Entry e) {
        actions.validated();
        if (e == null) {
            back();
            return;
        }
        switch (e.line().kind()) {
            case OPTION -> cycle(e, 1);
            case KEY -> {
                waitingKey = true;
                render();
            }
            case INPUT -> follow(actions.input(page, input.toString()));
            default -> follow(actions.item(page, e.line().text().strip()));
        }
    }

    private void follow(int next) {
        if (page == null) {
            return;                                   // l'action a ferme le menu
        }
        if (next == -2) {
            back();
        } else if (next >= 0) {
            push(next);
        }
    }

    // ------------------------------------------------------------------ trace

    /** Caracteres deja ecrits : le jeu ecrit l'ecran un caractere par tick ($5A5A2). */
    private float typed;
    private int drawn;

    /** Ecriture progressive de l'ecran. */
    void update(float tpf) {
        pulseT += tpf;
        pulseCursor();
        if (page == null || typed >= 10_000) {
            return;
        }
        int before = (int) typed;
        typed += tpf * 50f;
        if ((int) typed != before) {
            render();
        }
    }

    /**
     * Trace : chaque ligne a sa position depuis le haut (en lignes de la police), centree en
     * largeur ; la valeur d'un reglage a la position de son champ.
     */
    private void render() {
        node.detachAllChildren();
        if (page == null) {
            return;
        }
        drawn = 0;
        penX = -1;
        Entry sel = entries.isEmpty() ? null : current();
        float selX = -1;
        float selRow = 0;
        for (int i = 0; i < page.lines().size(); i++) {
            GameMenus.Line l = page.lines().get(i);
            boolean chosen = sel != null && sel.lineIndex() == i;
            switch (l.kind()) {
                case TEXT -> line(l.text(), l.y(), normalTable);
                case ITEM -> {
                    line(l.text(), l.y(), normalTable);
                    if (chosen) {
                        selX = endOf(l.text());
                        selRow = l.y();
                    }
                }
                default -> {
                    line(l.text(), l.y(), normalTable);
                    String v = valueText(l, chosen);
                    line(v, l.valueY(), normalTable);
                    if (chosen) {
                        selX = endOf(v);
                        selRow = l.valueY();
                    }
                }
            }
        }
        if (typed < drawn) {
            if (penX >= 0) {
                cursorAt(penX, penRow);                // l'ecriture en cours : le curseur suit la plume
            }
        } else if (selX >= 0) {
            cursorAt(selX, selRow);
        }
    }

    /** Position de la plume : fin du dernier caractere ecrit. */
    private float penX;
    private float penRow;

    /** Abscisse a l'ecran de la fin du texte {@code s}, centre comme {@link #line}. */
    private float endOf(String s) {
        String t = s.strip();
        if (t.isEmpty()) {
            return screenW / 2f;
        }
        return (screenW + painter.width(t)) / 2f;
    }

    private String valueText(GameMenus.Line l, boolean chosen) {
        return switch (l.kind()) {
            case OPTION -> l.choices().isEmpty() ? "" : l.choices().get(Math.min(valueOf(l), l.choices().size() - 1));
            case INPUT -> input.toString();                 // le pave du curseur suit la saisie
            case KEY -> chosen && waitingKey ? "?" : actions.keyName(l.text());
            default -> "";
        };
    }

    /** Pave du curseur ($5694C de large, une ligne de haut) a partir de {@code x}. */
    private void cursorAt(float x, float row) {
        if (assets == null) {
            return;
        }
        float lh = painter.lineHeight();
        float w = lh * CURSOR_WIDTH / LINE_PIXELS;
        com.jme3.scene.Geometry q = new com.jme3.scene.Geometry("curseur", new com.jme3.scene.shape.Quad(w, lh));
        com.jme3.material.Material m = new com.jme3.material.Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        boolean add = cursor.a == ADDITIVE;
        m.setColor("Color", add ? new com.jme3.math.ColorRGBA(cursor.r, cursor.g, cursor.b, 1f) : cursor);
        m.getAdditionalRenderState().setBlendMode(add ? com.jme3.material.RenderState.BlendMode.Additive
                : com.jme3.material.RenderState.BlendMode.PremultAlpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        q.setMaterial(m);
        q.setQueueBucket(com.jme3.renderer.queue.RenderQueue.Bucket.Gui);
        q.setLocalTranslation(x, screenH - (row + 1) * lh, 0.5f);
        node.attachChild(q);
        cursorPad = add ? m : null;
        pulseCursor();
    }

    /** Pave du curseur en mode 24 bits : l'ajout suit $56948, qui pulse ($533F8, $5AB8C). */
    private com.jme3.material.Material cursorPad;
    private float pulseT;

    private void pulseCursor() {
        if (cursorPad != null) {
            float k = LiftScreen.pulseAt((int) (pulseT * 50)) / 255f;
            cursorPad.setColor("Color", new com.jme3.math.ColorRGBA(k, k, k, 1f));
        }
    }

    /** Largeur du pave du curseur et hauteur d'une ligne, en pixels de la vue 320 x 250. */
    private static final float CURSOR_WIDTH = 16f;
    private static final float LINE_PIXELS = 26f;

    private void line(String s, float row, int table) {
        String t = s.strip();
        if (t.isEmpty()) {
            return;
        }
        int left = (int) typed - drawn;
        drawn += t.length();
        if (left <= 0) {
            return;
        }
        float lh = painter.lineHeight();
        float x = (screenW - painter.width(t)) / 2f;
        String shown = left < t.length() ? t.substring(0, left) : t;
        painter.draw(node, shown, x, screenH - (row + 1) * lh, additiveText ? GlyphPainter.ADDITIVE : table, 0);
        penX = x + painter.width(shown);
        penRow = row;
    }
}
