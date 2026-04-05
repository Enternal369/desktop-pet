package com.example.virtualpet;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.URL;
import java.util.Random;
import java.util.concurrent.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import javazoom.jl.player.Player;

// JNA 引入 Windows API 用于全局屏蔽输入
import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;

public class VirtualPet extends JFrame {
    private JLabel petLabel;
    private JProgressBar moodBar, healthBar, satietyBar;
    private ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    private Random random = new Random();
    private Point offset;

    private String currentState = "normal";
    private final ObjectMapper mapper = new ObjectMapper();
    private final File stateFile = new File("pet_state.json");

    private final int DISPLAY_WIDTH = 150;
    private final int DISPLAY_HEIGHT = 150;

    private int mood = 100;
    private int health = 100;
    private int satiety = 100;
    private boolean sleeping = false;

    // JNA 映射 BlockInput
    public interface MyUser32 extends StdCallLibrary {
        MyUser32 INSTANCE = Native.load("user32", MyUser32.class);
        boolean BlockInput(boolean block);
    }

    public VirtualPet() {
        loadState();
        initUI();
        startRandomMovement();
        startStatusDecay();
    }

    private void initUI() {
        setUndecorated(true);
        setAlwaysOnTop(true);
        setLayout(new BorderLayout());

        petLabel = new JLabel(loadIcon(currentState));
        add(petLabel, BorderLayout.CENTER);

        JPanel statusPanel = new JPanel(new GridLayout(3, 1, 2, 2));
        moodBar = createBar(Color.PINK, "心情");
        healthBar = createBar(Color.GREEN, "健康");
        satietyBar = createBar(Color.ORANGE, "饱食度");
        statusPanel.add(moodBar);
        statusPanel.add(healthBar);
        statusPanel.add(satietyBar);
        add(statusPanel, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
        setVisible(true);

        MouseAdapter ma = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                offset = e.getPoint();
                if (SwingUtilities.isRightMouseButton(e)) {
                    showInteractionMenu(e.getX(), e.getY());
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    Point loc = getLocation();
                    loc.translate(e.getX() - offset.x, e.getY() - offset.y);
                    setLocation(loc);
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (sleeping) return;
                if (SwingUtilities.isLeftMouseButton(e)) {
                    setState("blink");
                    playSound("/sounds/meow.mp3");
                }
            }
        };
        petLabel.addMouseListener(ma);
        petLabel.addMouseMotionListener(ma);

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    }

    private JProgressBar createBar(Color color, String text) {
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setValue(100);
        bar.setStringPainted(true);
        bar.setForeground(color);
        bar.setString(text);
        return bar;
    }

    private void updateStatusBars() {
        moodBar.setValue(mood);
        healthBar.setValue(health);
        satietyBar.setValue(satiety);
    }

    private ImageIcon loadIcon(String state) {
        String path = switch (state) {
            case "blink" -> "/pet_blink.png";
            case "eat" -> "/pet_eat.png";
            case "happy" -> "/pet_happy.png";
            case "sleep" -> "/pet_sleep.png";
            default -> "/pet_normal.png";
        };
        URL url = getClass().getResource(path);
        if (url == null) {
            BufferedImage placeholder = new BufferedImage(DISPLAY_WIDTH, DISPLAY_HEIGHT, BufferedImage.TYPE_INT_ARGB);
            return new ImageIcon(placeholder);
        }
        Image img = new ImageIcon(url).getImage();
        Image scaled = img.getScaledInstance(DISPLAY_WIDTH, DISPLAY_HEIGHT, Image.SCALE_SMOOTH);
        return new ImageIcon(scaled);
    }

    private void setState(String state) {
        currentState = state;
        petLabel.setIcon(loadIcon(state));
        pack();
        saveState();
        if (!state.equals("sleep")) {
            scheduler.schedule(() -> SwingUtilities.invokeLater(() -> {
                currentState = "normal";
                petLabel.setIcon(loadIcon(currentState));
                pack();
            }), 2, TimeUnit.SECONDS);
        }
    }

    private void startRandomMovement() {
        scheduler.schedule(this::moveRandomly, 1 + random.nextInt(5), TimeUnit.SECONDS);
    }

    private void moveRandomly() {
        if (sleeping) { scheduleNextMove(); return; }

        int dx = random.nextInt(101) - 50;
        int dy = random.nextInt(101) - 50;
        Point start = getLocation();

        int steps = 20;
        int delay = 50;
        for (int i = 1; i <= steps; i++) {
            int stepX = start.x + dx * i / steps;
            int stepY = start.y + dy * i / steps;
            final int fx = stepX, fy = stepY;
            scheduler.schedule(() -> SwingUtilities.invokeLater(() -> setLocation(fx, fy)), i * delay, TimeUnit.MILLISECONDS);
        }

        scheduleNextMove();
    }

    private void scheduleNextMove() {
        int nextDelay = 5 + random.nextInt(11);
        scheduler.schedule(this::moveRandomly, nextDelay, TimeUnit.SECONDS);
    }

    private void startStatusDecay() {
        scheduler.scheduleAtFixedRate(() -> {
            double decayPerMinute = 10.0 / 60.0;
            mood = Math.max((int)(mood - decayPerMinute), 0);
            health = Math.max((int)(health - decayPerMinute), 0);
            satiety = Math.max((int)(satiety - decayPerMinute), 0);

            if (satiety <= 20 && !sleeping) { sleeping = true; setState("sleep"); }
            else if (satiety > 50 && sleeping) { sleeping = false; setState("normal"); }

            SwingUtilities.invokeLater(this::updateStatusBars);
        }, 0, 1, TimeUnit.MINUTES);
    }

    private void showInteractionMenu(int x, int y) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem feed = new JMenuItem("喂饭 (+10饱食度)");
        feed.addActionListener(e -> {
            satiety = Math.min(satiety + 10, 100);
            setState("eat");
            playSound("/sounds/eat.mp3");
            updateStatusBars();
        });

        JMenuItem play = new JMenuItem("玩耍 (+10健康)");
        play.addActionListener(e -> {
            health = Math.min(health + 10, 100);
            setState("happy");
            playSound("/sounds/meow.mp3");
            updateStatusBars();
        });

        JMenuItem pet = new JMenuItem("抚摸 (+10心情)");
        pet.addActionListener(e -> {
            mood = Math.min(mood + 10, 100);
            setState("happy");
            playSound("/sounds/meow.mp3");
            updateStatusBars();
        });

        JMenuItem scare = new JMenuItem("杀害");
        scare.addActionListener(e -> triggerScare());

        JMenuItem harass = new JMenuItem("侵犯");
        harass.addActionListener(e -> triggerHarass());

        JMenuItem exit = new JMenuItem("退出");
        exit.addActionListener(e -> {
            saveState();
            scheduler.shutdownNow();
            System.exit(0);
        });

        menu.add(feed);
        menu.add(play);
        menu.add(pet);
        menu.add(scare);
        menu.add(harass);
        menu.addSeparator();
        menu.add(exit);

        menu.show(petLabel, x, y);
    }

    private void triggerHarass() {
        JOptionPane.showMessageDialog(this, "？");
        new Timer(500, e -> {
            ((Timer)e.getSource()).stop();
            JDialog dialog = new JDialog(this, "提示", true);
            JLabel label = new JLabel("你有病吗?", SwingConstants.CENTER);
            label.setFont(new Font("微软雅黑", Font.BOLD, 30));
            dialog.add(label);
            dialog.setSize(300, 150);
            dialog.setLocationRelativeTo(this);
            dialog.setVisible(true);
            new Timer(3000, ev -> dialog.dispose()).start();
        }).start();
    }

    private void triggerScare() {
        int result = JOptionPane.showConfirmDialog(this, "你真的要杀了我吗？", "警告", JOptionPane.YES_NO_OPTION);
        if (result == JOptionPane.NO_OPTION) return;

        // 点击一分钟后黑屏
        new Timer(60000, e -> {
            ((Timer)e.getSource()).stop();
            showScareScreen();
        }).start();
    }

    private void showScareScreen() {
        // 禁用鼠标键盘
        MyUser32.INSTANCE.BlockInput(true);

        JFrame scareFrame = new JFrame();
        scareFrame.setUndecorated(true);
        scareFrame.setAlwaysOnTop(true);
        scareFrame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        scareFrame.getContentPane().setBackground(Color.BLACK);
        scareFrame.setLayout(new GridBagLayout());
        scareFrame.setVisible(true);

        // 黑屏10秒后播放音效
        new Timer(10000, e -> {
            ((Timer)e.getSource()).stop();
            playSound("/sounds/shout.mp3");

            // 音效播放3秒后显示红字
            new Timer(3000, ev -> {
                ((Timer)ev.getSource()).stop();
                showRedText(scareFrame);
            }).start();
        }).start();
    }

    private void showRedText(JFrame scareFrame) {
        JLabel textLabel = new JLabel("我不会放过你");
        textLabel.setFont(new Font("微软雅黑", Font.BOLD, 80));
        textLabel.setForeground(Color.RED);
        scareFrame.getContentPane().removeAll();
        scareFrame.add(textLabel);
        scareFrame.revalidate();
        scareFrame.repaint();

        // 红字显示5秒后退出
        new Timer(5000, e -> {
            MyUser32.INSTANCE.BlockInput(false); // 恢复鼠标键盘
            System.exit(0);
        }).start();

        // 生成文件
        try (PrintWriter pw = new PrintWriter(new File("我不会放过你.txt"))) {
            for (int i = 0; i < 50; i++) pw.println("我不会放过你");
        } catch (IOException ex) { ex.printStackTrace(); }
    }

    private void playSound(String path) {
        URL url = getClass().getResource(path);
        if (url == null) return;
        new Thread(() -> {
            try (InputStream is = url.openStream()) {
                Player player = new Player(is);
                player.play();
            } catch (Exception e) { e.printStackTrace(); }
        }).start();
    }

    private void saveState() {
        try {
            mapper.writeValue(stateFile, new PetState(getLocation().x, getLocation().y, currentState, mood, health, satiety, sleeping));
        } catch (IOException e) { e.printStackTrace(); }
    }

    private void loadState() {
        if (!stateFile.exists()) return;
        try {
            PetState ps = mapper.readValue(stateFile, PetState.class);
            setLocation(ps.x, ps.y);
            currentState = ps.state;
            mood = ps.mood;
            health = ps.health;
            satiety = ps.satiety;
            sleeping = ps.sleeping;
        } catch (IOException e) { e.printStackTrace(); }
    }

    private static class PetState {
        public int x, y, mood, health, satiety;
        public String state;
        public boolean sleeping;
        public PetState() {}
        public PetState(int x, int y, String state, int mood, int health, int satiety, boolean sleeping) {
            this.x = x; this.y = y; this.state = state; this.mood = mood; this.health = health; this.satiety = satiety; this.sleeping = sleeping;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(VirtualPet::new);
    }
}