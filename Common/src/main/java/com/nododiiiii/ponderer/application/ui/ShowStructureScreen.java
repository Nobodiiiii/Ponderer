package com.nododiiiii.ponderer.application.ui;

import com.nododiiiii.ponderer.support.ui.UIText;
import com.nododiiiii.ponderer.editor.capture.PickState;
import com.nododiiiii.ponderer.scene.DslScene;
import com.nododiiiii.ponderer.application.ui.widgets.PondererGuiIcons;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;
import java.util.List;

/** Editor for "show_structure" step - optional height and optional structure reference. */
public class ShowStructureScreen extends AbstractStructureStepEditorScreen {

    private final StepTextFieldHandle scaleField = new StepTextFieldHandle("scale");
    private final StepTextFieldHandle rotationField = new StepTextFieldHandle("rotation");
    private final StepXyzFieldHandle posField = new StepXyzFieldHandle("pos");
    private final StepXyzFieldHandle pos2Field = new StepXyzFieldHandle("pos2");

    public ShowStructureScreen(DslScene scene, int sceneIndex, SceneEditorScreen parent) {
        this(scene, sceneIndex, parent, -1, null);
    }

    public ShowStructureScreen(DslScene scene, int sceneIndex, SceneEditorScreen parent,
                               int editIndex, @Nullable DslScene.DslStep step) {
        super(Component.translatable("ponderer.ui.show_structure"), scene, sceneIndex, parent, editIndex, step);
    }

    @Override protected String getHeaderTitle() { return UIText.of("ponderer.ui.show_structure"); }

    @Override
    protected void collectStepEntries(List<com.nododiiiii.ponderer.application.ui.widgets.DeclarativeFormEntry> entries) {
        entries.add(FieldSpecs.typedText(
            FieldType.STRUCTURE,
            structureField,
            "ponderer.ui.show_structure.structure",
            "ponderer.ui.show_structure.structure.tooltip",
            UIText.of("ponderer.ui.show_structure.structure.hint"),
            105,
            FieldDecorators.iconAction(PondererGuiIcons.STRUCTURE,
                UIText.of("ponderer.ui.show_structure.browse.tooltip"), this::openFilePicker)));
        entries.add(FieldSpecs.number(
            scaleField,
            "ponderer.ui.show_structure.scale",
            "ponderer.ui.show_structure.scale.tooltip",
            "1.0",
            60,
            null,
            FieldDecorators.type(FieldType.SCALE)));
        entries.add(FieldSpecs.number(
            rotationField,
            "ponderer.ui.show_structure.rotation",
            "ponderer.ui.show_structure.rotation.tooltip",
            "0",
            60,
            null,
            FieldDecorators.type(FieldType.ANGLE)));
        entries.add(FieldSpecs.xyz(
            posField,
            "ponderer.ui.show_structure.pos_from",
            "ponderer.ui.show_structure.pos_from.tooltip",
            PickState.TargetField.POS1));
        entries.add(FieldSpecs.xyz(
            pos2Field,
            "ponderer.ui.show_structure.pos_to",
            "ponderer.ui.show_structure.pos_to.tooltip",
            PickState.TargetField.POS2));
    }

    @Override
    protected void populateFromStep(DslScene.DslStep step) {
        super.populateFromStep(step);
        if (step.scale != null) scaleField.setValue(String.valueOf(step.scale));
        if (step.rotation != null) rotationField.setValue(String.valueOf(step.rotation));
        if (step.blockPos != null && step.blockPos.size() >= 3) {
            posField.setValue(step.blockPos.get(0), step.blockPos.get(1), step.blockPos.get(2));
        }
        if (step.blockPos2 != null && step.blockPos2.size() >= 3) {
            pos2Field.setValue(step.blockPos2.get(0), step.blockPos2.get(1), step.blockPos2.get(2));
        }
        if (step.structure != null && !step.structure.isBlank()) structureField.setValue(step.structure);
    }

    @Override
    protected String getStepType() { return "show_structure"; }

    @Nullable
    @Override
    protected DslScene.DslStep buildStructureStep() {
        DslScene.DslStep s = new DslScene.DslStep();
        s.type = "show_structure";
        String sv = scaleField.getValue().trim();
        if (!sv.isEmpty()) {
            Float sc = parseFloat(sv, "Scale");
            if (sc == null) return null;
            s.scale = sc;
        }
        String rv = rotationField.getValue().trim();
        if (!rv.isEmpty()) {
            Float rotation = parseFloat(rv, "Rotation");
            if (rotation == null) return null;
            s.rotation = rotation;
        }

        Integer px = parseOptionalInt(posField.x(), "From X");
        Integer py = parseOptionalInt(posField.y(), "From Y");
        Integer pz = parseOptionalInt(posField.z(), "From Z");
        boolean hasPos1 = px != null || py != null || pz != null;
        if (hasPos1 && (px == null || py == null || pz == null)) {
            setErrorMessage(UIText.of("ponderer.ui.show_structure.error.partial_from"));
            return null;
        }

        String pos2X = pos2Field.x().trim();
        String pos2Y = pos2Field.y().trim();
        String pos2Z = pos2Field.z().trim();
        boolean hasPos2 = !pos2X.isEmpty() || !pos2Y.isEmpty() || !pos2Z.isEmpty();
        Integer px2 = null;
        Integer py2 = null;
        Integer pz2 = null;
        if (hasPos2) {
            if (pos2X.isEmpty() || pos2Y.isEmpty() || pos2Z.isEmpty()) {
                setErrorMessage(UIText.of("ponderer.ui.show_structure.error.partial_to"));
                return null;
            }
            px2 = parseBlockCoordinate(pos2X, "To X");
            py2 = parseBlockCoordinate(pos2Y, "To Y");
            pz2 = parseBlockCoordinate(pos2Z, "To Z");
            if (px2 == null || py2 == null || pz2 == null) return null;
        }
        if (hasPos2 && !hasPos1) {
            setErrorMessage(UIText.of("ponderer.ui.show_structure.error.partial_from"));
            return null;
        }
        if (hasPos1) s.blockPos = java.util.List.of(px, py, pz);
        if (hasPos2) s.blockPos2 = java.util.List.of(px2, py2, pz2);

        String structure = structureField.getValue().trim();
        if (!structure.isEmpty()) {
            if (isNumeric(structure)) {
                setErrorMessage(UIText.of("ponderer.ui.show_structure.structure.error.no_index"));
                return null;
            }

            s.structure = structure;
        }
        return s;
    }

    @Nullable
    private Integer parseOptionalInt(String raw, String label) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) return null;
        return parseBlockCoordinate(trimmed, label);
    }

    private boolean isNumeric(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return !value.isEmpty();
    }
}
