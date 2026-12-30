package cn.aivideo.machinearena;

import java.util.HashMap;
import java.util.Map;

/** StructureLib offsets refer to the front-facing main piece from the GTNH 2.9.3 controller. */
public final class StructureProfile {
    public final int controller, width, height, depth, blocks;
    public final int offsetX, offsetY, offsetZ;
    public final double frontX, frontY, frontZ;
    private final Map<Character, String> alternatives = new HashMap<>();
    private final String required;

    StructureProfile(int controller, int width, int height, int depth, int blocks,
                     int offsetX, int offsetY, int offsetZ, char hatch, String casing) {
        this(controller, width, height, depth, blocks, offsetX, offsetY, offsetZ, hatch, casing, "");
    }

    StructureProfile(int controller, int width, int height, int depth, int blocks,
                     int offsetX, int offsetY, int offsetZ, char hatch, String casing, String required) {
        this.controller = controller;
        this.width = width;
        this.height = height;
        this.depth = depth;
        this.blocks = blocks;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
        this.required = required;
        if (offsetX < 0 || offsetX >= width || offsetY < 0 || offsetY >= height
                || offsetZ < 0 || offsetZ >= depth || blocks < 1 || blocks > width * height * depth) {
            throw new IllegalArgumentException("主控偏移或方块数异常 " + controller);
        }
        // The dummy world faces SOUTH. The front glow sits just outside the controller face.
        frontX = offsetX + 0.5 - width * 0.5;
        frontY = height - offsetY - 0.5;
        frontZ = depth * 0.5 - offsetZ + 0.36;
        alternative(hatch, casing);
    }

    StructureProfile alternative(char marker, String casing) {
        if (required(marker) || alternatives.containsKey(marker) || casing.isEmpty()) {
            throw new IllegalArgumentException("结构元素冲突 " + controller + " " + marker);
        }
        alternatives.put(marker, casing);
        return this;
    }

    public String casing(char marker) {
        return alternatives.get(marker);
    }

    public boolean required(char marker) {
        return required.indexOf(marker) >= 0;
    }
}
