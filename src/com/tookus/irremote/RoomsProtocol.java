package com.tookus.irremote;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pure helpers for user-created rooms (unit-tested; MainActivity owns
 *  JSON persistence + UI). Rooms are fully user-created and renameable:
 *  the names/icons below are only optional generic starting points —
 *  nothing personal is preset, and a room can be called anything.
 *  A device/light may belong to several rooms at once. Members are
 *  stored as "dev:<id>" / "light:<id>" so the two lists never collide. */
public final class RoomsProtocol {
    private RoomsProtocol() {}

    /** Icon kinds the room editor offers (drawn vectors in MainActivity). */
    public static final String[] ICONS = {
            "sofa", "kitchen", "bed", "game", "kids", "bath", "office", "home"};
    public static final String[] ICON_LABELS = {
            "Living", "Kitchen", "Bedroom", "Game", "Kids", "Bath", "Office", "Home"};
    /** Optional generic name suggestions — tapping one just fills the
     *  custom name field; the user can type anything instead. */
    public static final String[] SUGGESTED_NAMES = {
            "Living Room", "Kitchen", "Bedroom", "Game Room", "Office", "Bathroom"};

    public static boolean isIcon(String icon) {
        if (icon == null) return false;
        for (String i : ICONS) if (i.equals(icon)) return true;
        return false;
    }
    public static String validIcon(String icon) {
        return isIcon(icon) ? icon : "home";
    }
    /** Best-guess icon for a (generic or custom) room name. */
    public static String suggestIcon(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (n.contains("kitchen") || n.contains("dining")) return "kitchen";
        if (n.contains("bed") || n.contains("sleep")) return "bed";
        if (n.contains("game") || n.contains("gaming") || n.contains("theater")
                || n.contains("theatre") || n.contains("media")) return "game";
        if (n.contains("kid") || n.contains("child") || n.contains("nursery")
                || n.contains("play")) return "kids";
        if (n.contains("bath") || n.contains("shower")) return "bath";
        if (n.contains("office") || n.contains("desk") || n.contains("study")
                || n.contains("work")) return "office";
        if (n.contains("living") || n.contains("family") || n.contains("lounge")
                || n.contains("couch") || n.contains("den")) return "sofa";
        return "home";
    }

    public static String memberKey(String kind, String id) {
        return kind + ":" + (id == null ? "" : id);
    }
    public static boolean isMemberKey(String key) {
        return key != null && (key.startsWith("dev:") && key.length() > 4
                || key.startsWith("light:") && key.length() > 6);
    }
    /** Dedupe + drop malformed member keys, preserving order. */
    public static List<String> cleanMembers(Collection<String> members) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (members != null) for (String m : members)
            if (isMemberKey(m)) out.add(m);
        return new ArrayList<>(out);
    }
    /** Members that still exist (device/light not deleted). */
    public static List<String> pruneMembers(Collection<String> members,
                                            Set<String> existingKeys) {
        List<String> out = new ArrayList<>();
        for (String m : cleanMembers(members))
            if (existingKeys != null && existingKeys.contains(m)) out.add(m);
        return out;
    }
    /** Toggle one member in/out of a room; returns the new member list. */
    public static List<String> toggleMember(Collection<String> members, String key) {
        List<String> out = cleanMembers(members);
        if (!isMemberKey(key)) return out;
        if (out.contains(key)) out.remove(key); else out.add(key);
        return out;
    }

    /** Indices into the global list whose member key is in the room,
     *  in global order (so a room view matches the All view's order). */
    public static List<Integer> visibleIndices(List<String> globalKeys,
                                               Collection<String> members) {
        List<Integer> out = new ArrayList<>();
        if (globalKeys == null || members == null) return out;
        Set<String> set = new LinkedHashSet<>(cleanMembers(members));
        for (int i = 0; i < globalKeys.size(); i++)
            if (set.contains(globalKeys.get(i))) out.add(i);
        return out;
    }

    /** Reorder within a filtered (room) view without disturbing the
     *  global order of everything else: the visible items are permuted
     *  among the global slots they already occupy, hidden items keep
     *  their exact positions. from/to are positions in the visible list.
     *  Returns a new global list, or null on bad input. */
    public static <T> List<T> reorderVisibleSlots(List<T> global,
                                                  List<Integer> visibleIndices,
                                                  int from, int to) {
        if (global == null || visibleIndices == null) return null;
        int n = visibleIndices.size();
        if (from < 0 || from >= n || to < 0 || to >= n) return null;
        for (int idx : visibleIndices)
            if (idx < 0 || idx >= global.size()) return null;
        List<T> visible = new ArrayList<>();
        for (int idx : visibleIndices) visible.add(global.get(idx));
        T item = visible.remove(from);
        visible.add(to, item);
        List<T> out = new ArrayList<>(global);
        for (int i = 0; i < n; i++) out.set(visibleIndices.get(i), visible.get(i));
        return out;
    }

    /** Room names: trimmed, non-empty, unique ignoring case. */
    public static String cleanName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ");
    }
    public static boolean nameTaken(String name, Collection<String> existingNames,
                                    String exceptName) {
        String want = cleanName(name).toLowerCase(Locale.US);
        if (want.isEmpty() || existingNames == null) return false;
        String except = cleanName(exceptName).toLowerCase(Locale.US);
        for (String e : existingNames) {
            String en = cleanName(e).toLowerCase(Locale.US);
            if (en.equals(want) && !en.equals(except)) return true;
        }
        return false;
    }
}
