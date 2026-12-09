package com.nododiiiii.ponderer.runtime.ui;

import net.minecraft.client.gui.GuiGraphics;

public final class SectionHeaderStyle {

    public static final int TEXT_COLOR = 0xFFCCCC77;
    public static final int TEXT_LINE_GAP = 2;
    public static final int BOTTOM_PADDING = 2;
    private static final int LINE_COLOR = 0x40FFFFFF;

    private SectionHeaderStyle() {
    }

    public static void renderDivider(GuiGraphics graphics, int left, int right, int y) {
        graphics.fill(left, y, right, y + 1, LINE_COLOR);
    }
}
