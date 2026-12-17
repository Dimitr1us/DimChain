package dimcoin;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

final class Dashboard extends JFrame {
    private static final Color BG=new Color(16,16,20), CARD=new Color(29,29,36), FIELD=new Color(39,39,47),
            RED=new Color(221,43,65), TEXT=new Color(244,242,245), MUTED=new Color(170,169,180);
    private final Ledger ledger;
    private final Storage storage;
    private final int size;
    private final BlockingQueue<Main.Job> queue;
    private final AtomicBoolean cancel=new AtomicBoolean();
    private boolean busy,closing;
    private final JLabel balance=metric(), issued=metric(), blocks=metric(), reward=metric(), status=new JLabel("Готово"),
        walletInfo=new JLabel(), rate=metric(), elapsed=metric(), attempts=metric(), miningState=new JLabel("Ожидание");
    private final JComboBox<Ledger.Wallet> wallet=new JComboBox<>(), sender=new JComboBox<>(), recipient=new JComboBox<>(), miner=new JComboBox<>();
    private final JTextField address=new JTextField(), target=new JTextField(), amount=new JTextField("1.00"), walletName=new JTextField();
    private final JButton create=button("Создать кошелёк"), send=button("Отправить DMC"), start=button("Начать майнинг"),
        stop=button("Остановить"), copy=button("Копировать адрес"), verify=button("Проверить цепочку");
    private final DefaultTableModel blockModel=model("Блок","Время","Транзакции","Награда DMC","Nonce","Хеш"),
        txModel=model("ID","Отправитель","Получатель","Сумма DMC","Комиссия"),
        rankModel=model("MPI rank","Хешей","Время вычислений, мс","H/s");
    private final JTable blockTable=table(blockModel);
    private final JTextArea detail=new JTextArea();
    private final CardLayout pages=new CardLayout();
    private final JPanel content=new JPanel(pages);

    Dashboard(Ledger ledger,Storage storage,int size,BlockingQueue<Main.Job> queue) {
        super("Dimcoin — Blockchain & MPI");
        this.ledger=ledger; this.storage=storage; this.size=size; this.queue=queue;
        style();
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(960,650)); setSize(1240,790); setLocationRelativeTo(null);
        JPanel root=new JPanel(new BorderLayout(0,0)); root.setBackground(BG); setContentPane(root);
        JPanel sidebar=vertical(); sidebar.setBackground(new Color(21,21,26)); sidebar.setBorder(new EmptyBorder(24,18,24,18));
        sidebar.setPreferredSize(new Dimension(218,0));
        JPanel brand=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0)); brand.setOpaque(false);
        brand.add(new Logo()); JLabel title=new JLabel("DIMCOIN"); title.setFont(new Font("SansSerif",Font.BOLD,22)); title.setForeground(TEXT);
        brand.add(title); sidebar.add(brand); sidebar.add(Box.createVerticalStrut(38));
        ButtonGroup navigation=new ButtonGroup();
        String[] names={"Обзор","Кошельки","Переводы","Майнинг","Блокчейн"};
        for(String name:names) {
            JToggleButton b=new JToggleButton(name); b.setHorizontalAlignment(SwingConstants.LEFT);
            b.setFont(new Font("SansSerif",Font.BOLD,15)); b.setForeground(TEXT);
            b.setBackground(FIELD); b.setBorder(new EmptyBorder(13,15,13,15)); b.setFocusPainted(false);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE,48)); navigation.add(b); sidebar.add(b); sidebar.add(Box.createVerticalStrut(7));
            b.addActionListener(e->pages.show(content,name));
            if(name.equals(names[0])) b.setSelected(true);
        }
        sidebar.add(Box.createVerticalGlue());
        JLabel footer=new JLabel("MPI · "+size+" процессов"); footer.setForeground(MUTED); sidebar.add(footer);
        root.add(sidebar,BorderLayout.WEST);
        content.setBackground(BG); root.add(content,BorderLayout.CENTER);
        content.add(home(),names[0]); content.add(walletPage(),names[1]); content.add(transferPage(),names[2]);
        content.add(minePage(),names[3]); content.add(explorer(),names[4]);
        status.setForeground(MUTED); status.setBorder(new EmptyBorder(8,20,10,20)); root.add(status,BorderLayout.SOUTH);
        address.setEditable(false); detail.setEditable(false); detail.setLineWrap(true); detail.setWrapStyleWord(true);
        wallet.addActionListener(e->showWallet());
        recipient.addActionListener(e->{var w=selected(recipient); if(w!=null) target.setText(w.address());});
        create.addActionListener(e->action(()->{var w=ledger.createWallet(walletName.getText()); try { save(); } catch(Exception failure) { ledger.wallets.remove(w); throw failure; } walletName.setText(""); refresh(); wallet.setSelectedIndex(wallet.getItemCount()-1); status.setText("Кошелёк создан");}));
        copy.addActionListener(e->action(()->Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(address.getText()),null)));
        send.addActionListener(e->action(()->{var t=ledger.send(requireWallet(sender),target.getText().strip(),Ledger.parseMoney(amount.getText()));try { save(); } catch(Exception failure) { ledger.pending.remove(t); throw failure; }refresh();status.setText("Транзакция добавлена в мемпул");}));
        start.addActionListener(e->action(()->{
            Ledger.Block b=ledger.candidate(requireWallet(miner).address()); cancel.set(false); busy=true;
            attempts.setText("0");rate.setText("0 H/s");elapsed.setText("0.00 с");rankModel.setRowCount(0);
            miningState.setText("Поиск Nonce · блок #"+b.height());status.setText("Майнинг: "+size+" процессов MPI"); controls();
            queue.add(new Main.Job(b,cancel));
        }));
        stop.addActionListener(e->{cancel.set(true); stop.setEnabled(false); miningState.setText("Остановка после текущей порции…");});
        verify.addActionListener(e->action(()->{ledger.validate(); JOptionPane.showMessageDialog(this,"Цепочка, подписи, балансы и мемпул корректны.");}));
        blockTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting()) showBlock();});
        addWindowListener(new WindowAdapter(){@Override public void windowClosing(WindowEvent e){closing=true;if(busy){cancel.set(true);stop.setEnabled(false);status.setText("Завершение майнинга…");}else finishClose();}});
        // Явно задаём цвета компонентам, созданным до применения UIManager.
        styleInput(address); styleInput(target); styleInput(amount); styleInput(walletName);
        styleCombo(wallet); styleCombo(sender); styleCombo(recipient); styleCombo(miner);
        walletInfo.setForeground(RED);
        walletInfo.setFont(new Font("SansSerif", Font.BOLD, 13));
        miningState.setForeground(RED);
        miningState.setFont(new Font("SansSerif", Font.BOLD, 13));
        status.setForeground(MUTED);
        styleTextArea(detail);
        refresh();
    }
    private static void styleInput(JTextField field) {
        field.setOpaque(true);
        field.setBackground(BG);
        field.setForeground(TEXT);
        field.setCaretColor(RED);
        field.setSelectionColor(new Color(105, 30, 44));
        field.setSelectedTextColor(Color.WHITE);
        field.setDisabledTextColor(MUTED);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RED, 1),
                new EmptyBorder(6, 8, 6, 8)));
    }
    private static void styleCombo(JComboBox<Ledger.Wallet> combo) {
        combo.setOpaque(true);
        combo.setBackground(BG);
        combo.setForeground(TEXT);
        combo.setBorder(BorderFactory.createLineBorder(RED, 1));
        combo.setFocusable(true);
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focused) {
                JLabel cell = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
                cell.setOpaque(true);
                cell.setBackground(selected ? new Color(105, 30, 44) : BG);
                cell.setForeground(TEXT);
                cell.setBorder(new EmptyBorder(5, 7, 5, 7));
                list.setBackground(BG);
                list.setForeground(TEXT);
                list.setSelectionBackground(new Color(105, 30, 44));
                list.setSelectionForeground(Color.WHITE);
                return cell;
            }
        });
    }
    private static void styleTextArea(JTextArea area) {
        area.setOpaque(true);
        area.setBackground(CARD);
        area.setForeground(TEXT);
        area.setCaretColor(RED);
        area.setSelectionColor(new Color(105, 30, 44));
        area.setSelectedTextColor(Color.WHITE);
        area.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RED, 1),
                new EmptyBorder(8, 9, 8, 9)));
    }
    private void finishClose(){ queue.add(new Main.Job(null,cancel)); dispose(); }
    private static void style(){
        UIManager.put("Panel.background",BG); UIManager.put("Label.foreground",TEXT);
        UIManager.put("Button.background",RED); UIManager.put("Button.foreground",TEXT);
        UIManager.put("ToggleButton.select",RED); UIManager.put("ToggleButton.background",FIELD);
        // Поля ввода — тёмные, с контрастным текстом и красной квадратной рамкой.
        UIManager.put("TextField.background",BG); UIManager.put("TextField.foreground",TEXT);
        UIManager.put("TextField.caretForeground",RED);
        UIManager.put("TextField.selectionBackground",new Color(105,30,44));
        UIManager.put("TextField.selectionForeground",Color.WHITE);
        UIManager.put("TextArea.background",CARD); UIManager.put("TextArea.foreground",TEXT); UIManager.put("TextArea.caretForeground",RED);
        UIManager.put("ComboBox.background",BG); UIManager.put("ComboBox.foreground",TEXT);
        UIManager.put("ComboBox.selectionBackground",new Color(105,30,44));
        UIManager.put("ComboBox.selectionForeground",Color.WHITE);
        UIManager.put("List.background",BG); UIManager.put("List.foreground",TEXT);
        UIManager.put("List.selectionBackground",new Color(105,30,44)); UIManager.put("List.selectionForeground",Color.WHITE);
        UIManager.put("ComboBox.buttonBackground",BG); UIManager.put("ComboBox.disabledBackground",BG);
        UIManager.put("ComboBox.disabledForeground",MUTED); UIManager.put("ComboBox.buttonDarkShadow",RED);
        UIManager.put("Table.background",CARD); UIManager.put("Table.foreground",TEXT); UIManager.put("Table.selectionBackground",new Color(105,30,44));
        UIManager.put("Table.selectionForeground",Color.WHITE); UIManager.put("TableHeader.background",FIELD); UIManager.put("TableHeader.foreground",TEXT);
        UIManager.put("ScrollPane.background",CARD); UIManager.put("Viewport.background",CARD);
        UIManager.put("OptionPane.background",CARD); UIManager.put("OptionPane.messageForeground",TEXT);
        UIManager.put("Button.disabledText",MUTED);
    }
    private static JPanel vertical(){JPanel p=new JPanel();p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));p.setBackground(BG);return p;}
    private static JLabel metric(){ JLabel l=new JLabel("—"); l.setFont(new Font("SansSerif",Font.BOLD,25));l.setForeground(TEXT);return l;}
    private static JButton button(String name){JButton b=new JButton(name);b.setBackground(RED);b.setForeground(Color.WHITE);b.setFocusPainted(false);b.setFont(new Font("SansSerif",Font.BOLD,14));b.setBorder(new EmptyBorder(10,18,10,18));return b;}
    private static JLabel label(String s){
        JLabel l=new JLabel(s);
        boolean accent = "Баланс".equals(s) || "Состояние".equals(s);
        l.setForeground(accent ? RED : MUTED);
        l.setFont(new Font("SansSerif", accent ? Font.BOLD : Font.PLAIN, 13));
        return l;
    }
    private JPanel page(String heading,String sub){JPanel p=new JPanel(new BorderLayout(0,22));p.setBackground(BG);p.setBorder(new EmptyBorder(26,30,26,30));JPanel h=vertical();JLabel title=new JLabel(heading);title.setFont(new Font("SansSerif",Font.BOLD,32));h.add(title);h.add(Box.createVerticalStrut(5));h.add(label(sub));p.add(h,BorderLayout.NORTH);return p;}
    private static JPanel card(String title,JComponent body){JPanel p=new JPanel(new BorderLayout(0,9));p.setBackground(CARD);p.setBorder(new EmptyBorder(18,18,18,18));p.add(label(title),BorderLayout.NORTH);p.add(body,BorderLayout.CENTER);return p;}
    private static JPanel metrics(String[] names,JComponent[] vals){JPanel p=new JPanel(new GridLayout(1,names.length,12,0));p.setOpaque(false);for(int i=0;i<names.length;i++)p.add(card(names[i],vals[i]));p.setMaximumSize(new Dimension(Integer.MAX_VALUE,100));return p;}
    private static JPanel fields(Object... items){JPanel p=new JPanel(new GridBagLayout());p.setBackground(CARD);GridBagConstraints c=new GridBagConstraints();c.insets=new Insets(8,0,8,10);c.anchor=GridBagConstraints.WEST;c.fill=GridBagConstraints.HORIZONTAL;
        for(int i=0;i<items.length;i+=2){c.gridy=i/2;c.gridx=0;c.weightx=0;p.add(label((String)items[i]),c);c.gridx=1;c.weightx=1;p.add((Component)items[i+1],c);}return p;}
    private static JPanel buttons(JComponent... cs){JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,8,4));p.setOpaque(false);for(var c:cs)p.add(c);return p;}
    private static DefaultTableModel model(String... cols){return new DefaultTableModel(cols,0){@Override public boolean isCellEditable(int r,int c){return false;}};}
    private static JTable table(DefaultTableModel m){
        JTable t=new JTable(m);
        t.setOpaque(true);
        t.setBackground(CARD);
        t.setForeground(TEXT);
        t.setSelectionBackground(new Color(105,30,44));
        t.setSelectionForeground(Color.WHITE);
        t.setRowHeight(29);
        t.setShowVerticalLines(false);
        t.setGridColor(new Color(65,39,47));
        t.setFillsViewportHeight(true);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                JLabel cell = (JLabel) super.getTableCellRendererComponent(
                        table, value, selected, focused, row, column);
                cell.setOpaque(true);
                cell.setBackground(selected ? new Color(105,30,44) : CARD);
                cell.setForeground(Color.WHITE);
                cell.setBorder(new EmptyBorder(0, 7, 0, 7));
                return cell;
            }
        });
        JTableHeader header = t.getTableHeader();
        header.setReorderingAllowed(false);
        header.setOpaque(true);
        header.setBackground(FIELD);
        header.setForeground(TEXT);
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RED));
        header.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable table, Object value,
                    boolean selected, boolean focused, int row, int column) {
                JLabel cell = (JLabel) super.getTableCellRendererComponent(
                        table, value, selected, focused, row, column);
                cell.setOpaque(true);
                cell.setBackground(FIELD);
                cell.setForeground(TEXT);
                cell.setHorizontalAlignment(SwingConstants.CENTER);
                cell.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 1, 1, new Color(65,39,47)),
                        new EmptyBorder(4, 6, 4, 6)));
                return cell;
            }
        });
        return t;
    }
    private static JScrollPane scroll(Component c){
        JScrollPane s=new JScrollPane(c);
        s.setBackground(BG);
        s.getViewport().setBackground(CARD);
        s.setBorder(BorderFactory.createLineBorder(new Color(80,35,46)));
        JPanel corner = new JPanel();
        corner.setBackground(BG);
        s.setCorner(JScrollPane.LOWER_RIGHT_CORNER, corner);
        styleScrollBar(s.getVerticalScrollBar());
        styleScrollBar(s.getHorizontalScrollBar());
        return s;
    }

    /** Минималистичная полоса прокрутки: тёмная дорожка и тонкий красный ползунок. */
    private static void styleScrollBar(JScrollBar bar) {
        bar.setOpaque(true);
        bar.setBackground(BG);
        bar.setForeground(RED);
        bar.setUnitIncrement(24);
        bar.setBlockIncrement(120);
        bar.setUI(new BasicScrollBarUI() {
            @Override
            protected void configureScrollBarColors() {
                thumbColor = RED;
                thumbDarkShadowColor = RED;
                thumbHighlightColor = RED;
                thumbLightShadowColor = RED;
                trackColor = BG;
                trackHighlightColor = BG;
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return emptyScrollButton();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return emptyScrollButton();
            }

            @Override
            protected void paintTrack(Graphics g, JComponent component, Rectangle bounds) {
                g.setColor(BG);
                g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            protected void paintThumb(Graphics g, JComponent component, Rectangle bounds) {
                if (bounds.isEmpty() || !scrollbar.isEnabled()) return;
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(RED);
                if (scrollbar.getOrientation() == JScrollBar.VERTICAL) {
                    int width = Math.max(4, bounds.width - 4);
                    int height = Math.max(12, bounds.height - 4);
                    g2.fillRoundRect(bounds.x + 2, bounds.y + 2, width, height, 6, 6);
                } else {
                    int width = Math.max(12, bounds.width - 4);
                    int height = Math.max(4, bounds.height - 4);
                    g2.fillRoundRect(bounds.x + 2, bounds.y + 2, width, height, 6, 6);
                }
                g2.dispose();
            }
        });
        if (bar.getOrientation() == JScrollBar.VERTICAL) {
            bar.setPreferredSize(new Dimension(10, 48));
        } else {
            bar.setPreferredSize(new Dimension(48, 10));
        }
    }

    private static JButton emptyScrollButton() {
        JButton button = new JButton();
        button.setFocusable(false);
        button.setOpaque(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        return button;
    }

    /** Убирает системный светлый grip у разделителя и оставляет тонкую красную линию. */
    private static void styleSplitDivider(JSplitPane split) {
        split.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setColor(BG);
                        g2.fillRect(0, 0, getWidth(), getHeight());
                        g2.setColor(RED);
                        if (split.getOrientation() == JSplitPane.VERTICAL_SPLIT) {
                            g2.fillRect(0, Math.max(0, getHeight() / 2), getWidth(), 1);
                        } else {
                            g2.fillRect(Math.max(0, getWidth() / 2), 0, 1, getHeight());
                        }
                        g2.dispose();
                    }
                };
            }
        });
        split.setBackground(BG);
        split.setOpaque(true);
        split.setBorder(null);
        split.setDividerSize(7);
        split.setOneTouchExpandable(false);
    }

    private JPanel home(){JPanel p=page("Обзор сети","Dimcoin · Proof-of-Work · SHA-256");
        JPanel stack=vertical();stack.add(metrics(new String[]{"Баланс кошельков, DMC","Эмиссия, DMC","Блоки","Следующая награда, DMC"},new JComponent[]{balance,issued,blocks,reward}));
        stack.add(Box.createVerticalStrut(18));
        JTextArea about=new JTextArea("Dimcoin — локальный учебный блокчейн.\n\n1. Создай кошелёк.\n2. В разделе «Майнинг» выбери кошелёк и добудь первый блок.\n3. Создай второй кошелёк и отправь перевод.\n4. Добудь следующий блок, чтобы подтвердить транзакцию.\n\nСложность: 4 ведущих нуля. Комиссия: 0.10 DMC. Халвинг через каждые 100 блоков.");
        about.setEditable(false);about.setFont(new Font("SansSerif",Font.PLAIN,16));about.setLineWrap(true);about.setWrapStyleWord(true);styleTextArea(about);
        stack.add(card("Как начать",about));stack.add(Box.createVerticalGlue());p.add(stack);return p;}
    private JPanel walletPage(){JPanel p=page("Кошельки","ECDSA · secp256r1 · локальные ключи");
        JPanel a=vertical();a.add(card("Новый кошелёк",fields("Название",walletName,"",create)));a.add(Box.createVerticalStrut(16));
        a.add(card("Мои кошельки",fields("Кошелёк",wallet,"Адрес",address,"",copy,"Баланс",walletInfo)));a.add(Box.createVerticalGlue());p.add(a);return p;}
    private JPanel transferPage(){JPanel p=page("Переводы","Комиссия 0.10 DMC включается в вознаграждение майнера.");
        JPanel a=new JPanel(new BorderLayout(0,16));a.add(card("Новая транзакция",fields("Отправитель",sender,"Мой получатель",recipient,"Адрес получателя",target,"Сумма DMC",amount,"",send)),BorderLayout.NORTH);
        a.add(card("Мемпул · ожидают подтверждения",scroll(table(txModel))),BorderLayout.CENTER);p.add(a);return p;}
    private JPanel minePage(){JPanel p=page("Параллельный майнинг","MPJ Express · "+size+" процессов · каждый rank ищет собственные Nonce");
        JPanel a=new JPanel(new BorderLayout(0,16));JPanel top=vertical();top.add(card("Управление",fields("Кошелёк майнера",miner,"",buttons(start,stop),"Состояние",miningState)));
        top.add(Box.createVerticalStrut(12));top.add(metrics(new String[]{"Хешей всего","Скорость сети","Время"},new JComponent[]{attempts,rate,elapsed}));a.add(top,BorderLayout.NORTH);
        a.add(card("Вычисления по MPI rank",scroll(table(rankModel))));p.add(a);return p;}
    private JPanel explorer(){JPanel p=page("Обозреватель блокчейна","Выбери блок для просмотра заголовка, Merkle root и транзакций.");
        JPanel a=new JPanel(new BorderLayout(0,10));a.add(buttons(verify),BorderLayout.NORTH);
        detail.setFont(new Font("Monospaced",Font.PLAIN,12));styleTextArea(detail);JSplitPane split=new JSplitPane(JSplitPane.VERTICAL_SPLIT,scroll(blockTable),scroll(detail));split.setResizeWeight(.52);styleSplitDivider(split);a.add(split);p.add(a);return p;}
    private static Ledger.Wallet selected(JComboBox<Ledger.Wallet> c){return (Ledger.Wallet)c.getSelectedItem();}
    private static Ledger.Wallet requireWallet(JComboBox<Ledger.Wallet> c){var w=selected(c);if(w==null)throw new IllegalArgumentException("Сначала создай кошелёк");return w;}
    private void reload(JComboBox<Ledger.Wallet> c){var old=selected(c);c.removeAllItems();for(var w:ledger.wallets)c.addItem(w);if(old!=null)c.setSelectedItem(old);}
    private void showWallet(){var w=selected(wallet);address.setText(w==null?"":w.address());walletInfo.setText(w==null?"—":"Подтверждён: "+Ledger.money(ledger.confirmed(w.address()))+" DMC  |  Доступен: "+Ledger.money(ledger.available(w.address()))+" DMC");}
    private void refresh(){
        var s=ledger.replay();long all=0;for(var w:ledger.wallets)all+=s.balance(w.address());
        balance.setText(Ledger.money(all));issued.setText(Ledger.money(s.issued));blocks.setText(Integer.toString(ledger.chain.size()));reward.setText(Ledger.money(Ledger.reward(ledger.chain.size(),s.issued)));
        String oldTarget=target.getText();reload(wallet);reload(sender);reload(recipient);reload(miner);if(!oldTarget.isBlank())target.setText(oldTarget);showWallet();
        blockModel.setRowCount(0);for(var b:ledger.chain)blockModel.addRow(new Object[]{b.height(),b.height()==0?"Genesis":DateTimeFormatter.ofPattern("dd.MM HH:mm:ss").format(Instant.ofEpochMilli(b.timestamp()).atZone(ZoneId.systemDefault())),b.transactions().size(),Ledger.money(b.subsidy()),b.nonce(),b.hash()});
        txModel.setRowCount(0);for(var t:ledger.pending)txModel.addRow(new Object[]{t.id().substring(0,8),t.from().substring(0,12),t.to().substring(0,12),Ledger.money(t.amount()),Ledger.money(t.fee())});
        if(blockModel.getRowCount()>0)blockTable.setRowSelectionInterval(blockModel.getRowCount()-1,blockModel.getRowCount()-1);controls();
    }
    private void showBlock(){int i=blockTable.getSelectedRow();if(i<0||i>=ledger.chain.size()){detail.setText("");return;}var b=ledger.chain.get(i);
        StringBuilder d=new StringBuilder("Блок #"+b.height()+"\nHash: "+b.hash()+"\nPrevious: "+b.previous()+"\nMerkle root: "+b.merkle()+"\nMiner: "+b.miner()+"\nNonce: "+b.nonce()+"\nDifficulty: "+b.difficulty()+"\nSubsidy: "+Ledger.money(b.subsidy())+" DMC\n");
        long fees=0;for(var t:b.transactions()) fees+=t.fee();d.append("Fees: ").append(Ledger.money(fees)).append(" DMC\n\n");
        var level=new java.util.ArrayList<String>(); for(var t:b.transactions()) level.add(t.hash());
        d.append("Merkle tree (от листьев к корню):\n");int depth=0;
        while(!level.isEmpty()){d.append("Уровень ").append(depth++).append(":\n");for(String h:level)d.append(h).append("\n");if(level.size()==1)break;var next=new java.util.ArrayList<String>();for(int j=0;j<level.size();j+=2)next.add(Crypto.hash(level.get(j)+level.get(Math.min(j+1,level.size()-1))));level=next;}
        d.append("\n");
        for(var t:b.transactions())d.append("TX ").append(t.id()).append("\nFrom: ").append(t.from()).append("\nTo: ").append(t.to()).append("\nAmount: ").append(Ledger.money(t.amount())).append(" DMC\nSignature: ").append(t.signature()).append("\n\n");
        detail.setText(d.toString());detail.setCaretPosition(0);}
    private void controls(){create.setEnabled(!busy);send.setEnabled(!busy&&!ledger.wallets.isEmpty());start.setEnabled(!busy&&!ledger.wallets.isEmpty());stop.setEnabled(busy&&!cancel.get());verify.setEnabled(!busy);miner.setEnabled(!busy);}
    private void save() throws Exception {storage.save(ledger);}
    @FunctionalInterface interface Action{void run()throws Exception;}
    private void action(Action a){try{a.run();}catch(Exception e){refresh();status.setText("Ошибка: "+e.getMessage());JOptionPane.showMessageDialog(this,e.getMessage(),"Dimcoin",JOptionPane.ERROR_MESSAGE);}}
    void progress(Mining.Result r){attempts.setText(Long.toString(r.total()));rate.setText(String.format(Locale.ROOT,"%,.0f H/s",r.rate()));elapsed.setText(String.format(Locale.ROOT,"%.2f с",r.wallNanos()/1e9));rankModel.setRowCount(0);
        for(int i=0;i<size;i++){double ms=r.nanos()[i]/1e6;rankModel.addRow(new Object[]{i,r.attempts()[i],String.format(Locale.ROOT,"%.2f",ms),String.format(Locale.ROOT,"%.0f",r.attempts()[i]/Math.max(1e-9,ms/1000))});}}
    void complete(Ledger.Block block,Mining.Result r){progress(r);busy=false;
        if(r.nonce()>=0){action(()->{ledger.commit(block.seal(r.nonce()));try { save(); } catch(Exception failure) { ledger.chain.remove(ledger.chain.size()-1); ledger.pending.addAll(block.transactions()); miningState.setText("Ошибка сохранения · блок отменён"); throw failure; }refresh();miningState.setText("Блок #"+block.height()+" добавлен");status.setText("Блок сохранён · Nonce "+r.nonce());});}
        else {miningState.setText("Майнинг остановлен");status.setText("Майнинг отменён, мемпул сохранён");}
        controls();if(closing)finishClose();
    }
    static final class Logo extends JComponent{
        Logo(){setPreferredSize(new Dimension(42,42));}
        @Override protected void paintComponent(Graphics g){Graphics2D a=(Graphics2D)g.create();a.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);a.scale(getWidth()/512.0,getHeight()/512.0);a.setColor(new Color(34,20,25));a.fillOval(51,51,410,410);a.setStroke(new BasicStroke(12));a.setColor(RED);a.drawOval(74,74,364,364);a.setFont(new Font("SansSerif",Font.BOLD,320));a.drawString("D",137,365);a.fillRect(132,222,130,24);a.fillRect(132,271,130,24);a.dispose();}
    }
}
