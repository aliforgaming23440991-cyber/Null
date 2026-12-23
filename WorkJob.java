package dev.nullplugin;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** A /null break or /null build job: a queue of blocks the Nulls work through. */
public final class WorkJob {

    public enum Type { BREAK, BUILD }

    public final Type type;
    public final ArrayDeque<Block> queue;
    public final Material material;
    public final int total;
    public boolean outOfBlocks;

    public WorkJob(Type type, ArrayDeque<Block> queue, Material material, int total) {
        this.type = type;
        this.queue = queue;
        this.material = material;
        this.total = total;
    }

    /**
     * Region on the wall/floor the player is looking at.
     * Wall: width centred on the targeted block, height going UP from it, depth going into the wall
     * (or outward from the wall when building). Floor/ceiling: width along X (centred), "height" along Z.
     */
    public static List<Block> region(Block target, BlockFace face, int w, int h, int d, boolean build) {
        List<Block> out = new ArrayList<>();
        int fx = face.getModX();
        int fy = face.getModY();
        int fz = face.getModZ();

        Block start = build ? target.getRelative(face) : target;
        int dx = build ? fx : -fx;
        int dy = build ? fy : -fy;
        int dz = build ? fz : -fz;

        int wx;
        int wy = 0;
        int wz;
        int hx = 0;
        int hy;
        int hz = 0;
        int h0;
        if (fy == 0) {
            wx = -fz;
            wz = fx;
            hy = 1;
            h0 = 0;
        } else {
            wx = 1;
            wz = 0;
            hy = 0;
            hz = 1;
            h0 = -(h / 2);
        }
        int w0 = -(w / 2);

        for (int i = 0; i < d; i++) {
            for (int j = 0; j < w; j++) {
                for (int k = 0; k < h; k++) {
                    int ox = dx * i + wx * (w0 + j) + hx * (h0 + k);
                    int oy = dy * i + wy * (w0 + j) + hy * (h0 + k);
                    int oz = dz * i + wz * (w0 + j) + hz * (h0 + k);
                    out.add(start.getRelative(ox, oy, oz));
                }
            }
        }
        return out;
    }
}
