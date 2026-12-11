package com.pvp_utils.client.plugin;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.Undefined;

final class PluginWorldArguments {
    private PluginWorldArguments() {
    }

    static double distance(Object[] args) {
        if (args.length > 3) throw new IllegalArgumentException("entities accepts at most three arguments");
        return args.length == 0 || args[0] == Undefined.instance ? 64 : Math.clamp(number(args[0]), 1, 512);
    }

    static String entityType(Object[] args) {
        if (args.length < 3 || args[2] == Undefined.instance) return "";
        String type = Context.toString(args[2]);
        if (!type.isEmpty() && !type.equals("player") && !type.equals("mob")
                && !type.equals("item") && !type.equals("other")) {
            throw new IllegalArgumentException("Entity type must be player, mob, item or other");
        }
        return type;
    }

    static int[] block(Object[] args) {
        if (args.length != 3) throw new IllegalArgumentException("block requires three coordinates");
        return new int[]{blockCoordinate(args[0]), blockCoordinate(args[1]), blockCoordinate(args[2])};
    }

    private static int blockCoordinate(Object value) {
        double number = coordinate(value);
        if (number != Math.rint(number)) throw new IllegalArgumentException("Block coordinate must be an integer");
        return (int) number;
    }

    static double radius(Object[] args) {
        if (args.length == 0 || args[0] == Undefined.instance) return 16;
        return Math.clamp(number(args[0]), 1, 32);
    }

    static String filter(Object[] args) {
        if (args.length < 2 || args[1] == Undefined.instance) return "";
        String raw = Context.toString(args[1]).strip();
        if (raw.isEmpty()) return "";
        String[] ids = raw.split(",");
        if (ids.length > 64) throw new IllegalArgumentException("Too many block ids");
        for (String id : ids) {
            if (!id.strip().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid block id");
        }
        return raw;
    }

    static int blockLimit(Object[] args) {
        if (args.length < 3 || args[2] == Undefined.instance) return 512;
        double value = number(args[2]);
        if (value != Math.rint(value)) throw new IllegalArgumentException("Block limit must be an integer");
        return (int) Math.clamp(value, 1, 4096);
    }

    static int limit(Object[] args) {
        if (args.length < 2 || args[1] == Undefined.instance) return 64;
        double value = number(args[1]);
        if (value != Math.rint(value)) throw new IllegalArgumentException("Entity limit must be an integer");
        return (int) Math.clamp(value, 1, 128);
    }

    static double coordinate(Object value) {
        double number = number(value);
        if (Math.abs(number) > 30_000_000) throw new IllegalArgumentException("World coordinate exceeds limit");
        return number;
    }

    static double[] point(Object[] args) {
        if (args.length != 3) throw new IllegalArgumentException("project requires three coordinates");
        return new double[]{coordinate(args[0]), coordinate(args[1]), coordinate(args[2])};
    }

    static double[] points(Object[] args, Runnable budget) {
        if (args.length != 1 || !(args[0] instanceof NativeArray points)) {
            throw new IllegalArgumentException("projectMany requires an array of points");
        }
        long length = points.getLength();
        if (length > 256) throw new IllegalArgumentException("At most 256 points per projection batch");
        double[] result = new double[(int) length * 3];
        for (int i = 0; i < length; i++) {
            budget.run();
            Object value = points.get(i, points);
            if (!(value instanceof Scriptable point) || value instanceof NativeArray) {
                throw new IllegalArgumentException("Each point requires numeric x, y and z");
            }
            result[i * 3] = coordinate(ScriptableObject.getProperty(point, "x"));
            result[i * 3 + 1] = coordinate(ScriptableObject.getProperty(point, "y"));
            result[i * 3 + 2] = coordinate(ScriptableObject.getProperty(point, "z"));
        }
        return result;
    }

    private static double number(Object value) {
        if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())) {
            throw new IllegalArgumentException("Expected finite numeric argument");
        }
        return number.doubleValue();
    }
}
