package com.nododiiiii.ponderer.application.ui.widgets;

import com.nododiiiii.ponderer.runtime.ui.SectionHeaderStyle;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Shared section heading colors and spacing for button rows and compact item grid rows. */
public final class SectionHeaderRenderer {

    private static final int HIGHLIGHT_COLOR = 0xFFF3D46B;

    private SectionHeaderRenderer() {
    }

    private static int lineY(int rowY, int rowHeight) {
        int buttonBottom = EntryTextSupport.fullButtonY(rowY, rowHeight)
            + EntryTextSupport.fullButtonHeight(rowHeight);
        return Math.min(rowY + rowHeight, buttonBottom) - SectionHeaderStyle.BOTTOM_PADDING - 1;
    }

    public static int textY(Font font, int rowY, int rowHeight) {
        return lineY(rowY, rowHeight) - SectionHeaderStyle.TEXT_LINE_GAP - font.lineHeight;
    }

    public static void render(GuiGraphics graphics, Font font, String title, int left, int right,
                              int rowY, int rowHeight, boolean highlighted) {
        render(graphics, font, title, left, right, rowY, rowHeight,
            highlighted ? HIGHLIGHT_COLOR : SectionHeaderStyle.TEXT_COLOR);
    }

    public static void render(GuiGraphics graphics, Font font, String title, int left, int right,
                              int rowY, int rowHeight, int textColor) {
        graphics.drawString(font, font.plainSubstrByWidth(title, Math.max(0, right - left)),
            left, textY(font, rowY, rowHeight), textColor);
        SectionHeaderStyle.renderDivider(graphics, left, right, lineY(rowY, rowHeight));
    }
}
