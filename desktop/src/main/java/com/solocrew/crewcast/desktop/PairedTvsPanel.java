package com.solocrew.crewcast.desktop;

import com.solocrew.crewcast.desktop.theme.CrewcastTheme;
import com.solocrew.crewcast.desktop.ui.Fonts;
import com.solocrew.crewcast.desktop.ui.StyledButton;
import com.solocrew.crewcast.tv.PairedTv;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The TVs that were let in. Removing one works right away; it doesn't wait for Done. */
class PairedTvsPanel extends JPanel {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);

    private final List<PairedTv> tvs;
    private final Consumer<String> onRemove;

    PairedTvsPanel(List<PairedTv> tvs, Consumer<String> onRemove) {
        super(new MigLayout("ins 9 0, gap 6, fillx", "[grow,fill][]", "[]"));
        this.tvs = new ArrayList<>(tvs);
        this.onRemove = onRemove;
        setOpaque(false);
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, CrewcastTheme.DIVIDER));
        rebuild();
    }

    private void rebuild() {
        removeAll();
        JLabel title = new JLabel("Paired TVs");
        title.setFont(Fonts.ui(600, 13));
        title.setForeground(CrewcastTheme.TEXT);
        add(title, "span, wrap");
        if (tvs.isEmpty()) {
            add(meta("None yet. Open Crewcast on the TV and choose this computer."), "span, wrap");
        }
        for (PairedTv tv : tvs) {
            JLabel name = plainLabel(tv.name());
            name.setFont(Fonts.ui(500, 13));
            name.setForeground(CrewcastTheme.TEXT);
            JPanel text = new JPanel(new MigLayout("ins 0, gap 1", "[grow]", "[][]"));
            text.setOpaque(false);
            text.add(name, "wrap");
            text.add(meta("Paired " + DATE.format(tv.pairedInstant().atZone(ZoneId.systemDefault()))));
            StyledButton remove = new StyledButton("Remove");
            remove.setVariant(StyledButton.Variant.SECONDARY);
            remove.packToContent();
            remove.getAccessibleContext().setAccessibleName("Remove " + tv.name());
            remove.addActionListener(e -> {
                onRemove.accept(tv.id());
                tvs.remove(tv);
                rebuild();
            });
            add(text, "growx");
            add(remove, "wrap");
        }
        revalidate();
        repaint();
    }

    /** For text that comes from a TV. Swing would otherwise show a name starting with a tag as HTML. */
    static JLabel plainLabel(String text) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(text);
        return label;
    }

    private static JLabel meta(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Fonts.ui(500, 12.5f));
        label.setForeground(CrewcastTheme.META);
        return label;
    }
}
