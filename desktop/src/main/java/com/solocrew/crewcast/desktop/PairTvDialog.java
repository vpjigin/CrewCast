package com.solocrew.crewcast.desktop;

import com.solocrew.crewcast.desktop.theme.CrewcastTheme;
import com.solocrew.crewcast.desktop.ui.Fonts;
import com.solocrew.crewcast.desktop.ui.StyledButton;
import com.solocrew.crewcast.tv.PairingRequest;
import net.miginfocom.swing.MigLayout;

import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.KeyboardFocusManager;
import java.awt.Taskbar;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;

/** Asks whether a TV may watch. Closing it counts as no. */
class PairTvDialog extends JDialog {

    private final Consumer<Boolean> onAnswer;
    private boolean answered;

    PairTvDialog(JFrame main, PairingRequest request, Consumer<Boolean> onAnswer) {
        super(ownerFor(main), "Let a TV in?", ModalityType.DOCUMENT_MODAL);
        this.onAnswer = onAnswer;
        setLayout(new BorderLayout());
        getContentPane().setBackground(CrewcastTheme.WINDOW);
        add(content(request), BorderLayout.CENTER);
        add(buttons(), BorderLayout.SOUTH);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                answer(false);
            }
        });
        setResizable(false);
        pack();
        setLocationRelativeTo(main);
    }

    private static JPanel content(PairingRequest request) {
        JPanel body = new JPanel(new MigLayout("ins 24 28 20 28, gap 0, fillx", "[grow, center]", "[]"));
        body.setOpaque(false);
        JLabel title = PairedTvsPanel.plainLabel(request.tvName() + " wants to watch");
        title.setFont(Fonts.ui(700, 17));
        title.setForeground(CrewcastTheme.TEXT_TITLE);
        JLabel question = new JLabel("Does the TV show this code?");
        question.setFont(Fonts.ui(500, 13));
        question.setForeground(CrewcastTheme.TEXT);
        JLabel code = new JLabel(String.join(" ", request.code().split("")));
        code.setFont(Fonts.ui(700, 44));
        code.setForeground(CrewcastTheme.LINK);
        code.getAccessibleContext().setAccessibleName("Code " + request.code());
        JLabel note = new JLabel("<html><body style='width:300px;text-align:center'>If you allow it, this TV can watch "
                + "whenever you share, until you remove it in Settings.</body></html>");
        note.setFont(Fonts.ui(500, 12.5f));
        note.setForeground(CrewcastTheme.META);
        body.add(title, "wrap");
        body.add(question, "gaptop 8, wrap");
        body.add(code, "gaptop 10, wrap");
        body.add(note, "gaptop 12");
        return body;
    }

    private JPanel buttons() {
        JPanel footer = new JPanel(new MigLayout("ins 12 20, gap 8", "push[][]", "[]"));
        footer.setBackground(CrewcastTheme.TITLE_BAR);
        StyledButton deny = new StyledButton("Don't allow");
        deny.setVariant(StyledButton.Variant.SECONDARY);
        deny.packToContent();
        deny.addActionListener(e -> answer(false));
        StyledButton allow = new StyledButton("Allow");
        allow.setVariant(StyledButton.Variant.PRIMARY);
        allow.packToContent();
        allow.addActionListener(e -> answer(true));
        footer.add(deny);
        footer.add(allow);
        return footer;
    }

    private void answer(boolean allow) {
        if (answered) {
            return;
        }
        answered = true;
        dispose();
        onAnswer.accept(allow);
    }

    /** Someone is waiting at the TV, so this has to be noticed even when Crewcast is behind other windows. */
    void showInFront() {
        setAlwaysOnTop(true);
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.USER_ATTENTION)) {
                Taskbar.getTaskbar().requestUserAttention(true, false);
            }
        } catch (RuntimeException ignored) {
            // Only a hint; the dialog still opens.
        }
        setVisible(true);
    }

    /** An open Settings window would block a dialog that belongs to the main window. */
    private static Window ownerFor(JFrame main) {
        Window active = KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow();
        return active != null && active.isShowing() ? active : main;
    }
}
