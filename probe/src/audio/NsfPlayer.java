package audio;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 最小 NSF 播放器：执行原版 6502 音乐代码，捕获对 APU 寄存器的写入。
 *
 * 目的不是播放，而是取证，把原版音效的寄存器序列（period/duty/volume）
 * 原样提取出来，从而让本项目的合成参数有据可依，而不是靠耳朵猜。
 */
public final class NsfPlayer {

    static final int SENTINEL = 0xFFFE;

    final byte[] raw;
    int loadAddr, initAddr, playAddr, totalSongs, ntscSpeed;

    final int[] mem = new int[0x10000];
    int a, x, y, sp = 0xFD, pc;
    boolean fC, fZ, fI, fD, fB, fV, fN;

    final List<int[]> writes = new ArrayList<>();
    int frame;

    NsfPlayer(Path p) throws IOException {
        raw = Files.readAllBytes(p);
        if (raw.length < 0x80 || (raw[0] & 0xFF) != 'N' || (raw[1] & 0xFF) != 'E'
                || (raw[2] & 0xFF) != 'S' || (raw[3] & 0xFF) != 'M') {
            throw new IOException("not an NSF file");
        }
        totalSongs = raw[6] & 0xFF;
        loadAddr = (raw[8] & 0xFF) | ((raw[9] & 0xFF) << 8);
        initAddr = (raw[0x0A] & 0xFF) | ((raw[0x0B] & 0xFF) << 8);
        playAddr = (raw[0x0C] & 0xFF) | ((raw[0x0D] & 0xFF) << 8);
        ntscSpeed = (raw[0x6E] & 0xFF) | ((raw[0x6F] & 0xFF) << 8);
        for (int i = 0; i + 0x80 < raw.length; i++) {
            int addr = loadAddr + i;
            if (addr < 0x10000) mem[addr] = raw[0x80 + i] & 0xFF;
        }
    }

    String name() { return str(0x0E, 32); }
    String artist() { return str(0x2E, 32); }
    String copyright() { return str(0x4E, 32); }

    private String str(int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < len; i++) {
            int ch = raw[off + i] & 0xFF;
            if (ch == 0) break;
            sb.append((char) ch);
        }
        return sb.toString().trim();
    }

    void reset() {
        a = x = y = 0;
        sp = 0xFD;
        fC = fZ = fI = fD = fB = fV = fN = false;
        writes.clear();
        frame = 0;
    }

    /** 调用 init(song) 或 play()，返回到哨兵地址即认为例程结束。 */
    void call(int addr, int aParam) {
        a = aParam & 0xFF;
        push((SENTINEL - 1) >> 8);
        push((SENTINEL - 1) & 0xFF);
        pc = addr & 0xFFFF;
        int guard = 0;
        while (pc != SENTINEL) {
            step();
            if (++guard > 3_000_000) {
                throw new IllegalStateException("6502 执行超限，疑似死循环 @pc="
                        + Integer.toHexString(pc));
            }
        }
    }

    private void push(int v) { mem[0x100 + sp] = v & 0xFF; sp = (sp - 1) & 0xFF; }
    private int pop() { sp = (sp + 1) & 0xFF; return mem[0x100 + sp] & 0xFF; }

    int rd(int addr) {
        addr &= 0xFFFF;
        if (addr == 0x2002) {
            // PPU status：bit7 翻转，模拟 vblank 轮询，避免引擎死等
            return (frame & 1) == 0 ? 0x80 : 0x00;
        }
        if (addr >= 0x4000 && addr <= 0x4017) return 0;
        return mem[addr];
    }

    void wr(int addr, int val) {
        addr &= 0xFFFF;
        val &= 0xFF;
        if (addr >= 0x4000 && addr <= 0x4017) {
            writes.add(new int[]{addr, val, frame});
            return;
        }
        if (addr >= 0x8000) return;
        mem[addr] = val;
    }

    private int imm() { int v = mem[pc] & 0xFF; pc = (pc + 1) & 0xFFFF; return v; }
    private int zp() { return imm(); }
    private int zpx() { return (imm() + x) & 0xFF; }
    private int zpy() { return (imm() + y) & 0xFF; }
    private int abs() { int lo = imm(); int hi = imm(); return lo | (hi << 8); }
    private int absx() { return (abs() + x) & 0xFFFF; }
    private int absy() { return (abs() + y) & 0xFFFF; }
    private int indx() { int z = (imm() + x) & 0xFF; return rd(z) | (rd((z + 1) & 0xFF) << 8); }
    private int indy() { int z = imm(); int ba = rd(z) | (rd((z + 1) & 0xFF) << 8); return (ba + y) & 0xFFFF; }
    private int rel() { int o = imm(); if (o >= 0x80) o -= 0x100; return (pc + o) & 0xFFFF; }

    private void nz(int val) { fZ = (val & 0xFF) == 0; fN = (val & 0x80) != 0; }

    private void adc(int val) {
        int sum = (a & 0xFF) + (val & 0xFF) + (fC ? 1 : 0);
        int res = sum & 0xFF;
        fC = sum > 0xFF;
        fV = ((a ^ res) & (val & 0xFF) ^ 0x80 & (val ^ res)) != 0
                && (((a ^ res) & (val ^ res) & 0x80) != 0);
        a = res;
        nz(a);
    }

    private void cmp(int reg, int val) { int t = (reg & 0xFF) - (val & 0xFF); fC = t >= 0; nz(t & 0xFF); }

    private void step() {
        int op = mem[pc] & 0xFF;
        pc = (pc + 1) & 0xFFFF;
        switch (op) {
            case 0x00 -> { push(pc >> 8); push(pc & 0xFF); fB = true; pc = rd(0xFFFE) | (rd(0xFFFF) << 8); }
            case 0xEA -> { }
            case 0x18 -> fC = false;
            case 0x38 -> fC = true;
            case 0x58 -> fI = false;
            case 0x78 -> fI = true;
            case 0xB8 -> fV = false;
            case 0xD8 -> fD = false;
            case 0xF8 -> fD = true;
            case 0xA9 -> { a = imm(); nz(a); }
            case 0xA5 -> { a = rd(zp()); nz(a); }
            case 0xB5 -> { a = rd(zpx()); nz(a); }
            case 0xAD -> { a = rd(abs()); nz(a); }
            case 0xBD -> { a = rd(absx()); nz(a); }
            case 0xB9 -> { a = rd(absy()); nz(a); }
            case 0xA1 -> { a = rd(indx()); nz(a); }
            case 0xB1 -> { a = rd(indy()); nz(a); }
            case 0xA2 -> { x = imm(); nz(x); }
            case 0xA6 -> { x = rd(zp()); nz(x); }
            case 0xB6 -> { x = rd(zpy()); nz(x); }
            case 0xAE -> { x = rd(abs()); nz(x); }
            case 0xBE -> { x = rd(absy()); nz(x); }
            case 0xA0 -> { y = imm(); nz(y); }
            case 0xA4 -> { y = rd(zp()); nz(y); }
            case 0xB4 -> { y = rd(zpx()); nz(y); }
            case 0xAC -> { y = rd(abs()); nz(y); }
            case 0xBC -> { y = rd(absx()); nz(y); }
            case 0x85 -> wr(zp(), a);
            case 0x95 -> wr(zpx(), a);
            case 0x8D -> wr(abs(), a);
            case 0x9D -> wr(absx(), a);
            case 0x99 -> wr(absy(), a);
            case 0x81 -> wr(indx(), a);
            case 0x91 -> wr(indy(), a);
            case 0x86 -> wr(zp(), x);
            case 0x96 -> wr(zpy(), x);
            case 0x8E -> wr(abs(), x);
            case 0x84 -> wr(zp(), y);
            case 0x94 -> wr(zpx(), y);
            case 0x8C -> wr(abs(), y);
            case 0xAA -> { x = a; nz(x); }
            case 0xA8 -> { y = a; nz(y); }
            case 0x8A -> { a = x; nz(a); }
            case 0x98 -> { a = y; nz(a); }
            case 0xBA -> { x = sp; nz(x); }
            case 0x9A -> sp = x;
            case 0xE8 -> { x = (x + 1) & 0xFF; nz(x); }
            case 0xC8 -> { y = (y + 1) & 0xFF; nz(y); }
            case 0xCA -> { x = (x - 1) & 0xFF; nz(x); }
            case 0x88 -> { y = (y - 1) & 0xFF; nz(y); }
            case 0xE6 -> { int m = zp(); int t = (rd(m) + 1) & 0xFF; wr(m, t); nz(t); }
            case 0xF6 -> { int m = zpx(); int t = (rd(m) + 1) & 0xFF; wr(m, t); nz(t); }
            case 0xEE -> { int m = abs(); int t = (rd(m) + 1) & 0xFF; wr(m, t); nz(t); }
            case 0xFE -> { int m = absx(); int t = (rd(m) + 1) & 0xFF; wr(m, t); nz(t); }
            case 0xC6 -> { int m = zp(); int t = (rd(m) - 1) & 0xFF; wr(m, t); nz(t); }
            case 0xD6 -> { int m = zpx(); int t = (rd(m) - 1) & 0xFF; wr(m, t); nz(t); }
            case 0xCE -> { int m = abs(); int t = (rd(m) - 1) & 0xFF; wr(m, t); nz(t); }
            case 0xDE -> { int m = absx(); int t = (rd(m) - 1) & 0xFF; wr(m, t); nz(t); }
            case 0x29 -> { a &= imm(); nz(a); }
            case 0x25 -> { a &= rd(zp()); nz(a); }
            case 0x35 -> { a &= rd(zpx()); nz(a); }
            case 0x2D -> { a &= rd(abs()); nz(a); }
            case 0x3D -> { a &= rd(absx()); nz(a); }
            case 0x39 -> { a &= rd(absy()); nz(a); }
            case 0x21 -> { a &= rd(indx()); nz(a); }
            case 0x31 -> { a &= rd(indy()); nz(a); }
            case 0x09 -> { a |= imm(); nz(a); }
            case 0x05 -> { a |= rd(zp()); nz(a); }
            case 0x15 -> { a |= rd(zpx()); nz(a); }
            case 0x0D -> { a |= rd(abs()); nz(a); }
            case 0x1D -> { a |= rd(absx()); nz(a); }
            case 0x19 -> { a |= rd(absy()); nz(a); }
            case 0x01 -> { a |= rd(indx()); nz(a); }
            case 0x11 -> { a |= rd(indy()); nz(a); }
            case 0x49 -> { a ^= imm(); nz(a); }
            case 0x45 -> { a ^= rd(zp()); nz(a); }
            case 0x55 -> { a ^= rd(zpx()); nz(a); }
            case 0x4D -> { a ^= rd(abs()); nz(a); }
            case 0x5D -> { a ^= rd(absx()); nz(a); }
            case 0x59 -> { a ^= rd(absy()); nz(a); }
            case 0x41 -> { a ^= rd(indx()); nz(a); }
            case 0x51 -> { a ^= rd(indy()); nz(a); }
            case 0x69 -> adc(imm());
            case 0x65 -> adc(rd(zp()));
            case 0x75 -> adc(rd(zpx()));
            case 0x6D -> adc(rd(abs()));
            case 0x7D -> adc(rd(absx()));
            case 0x79 -> adc(rd(absy()));
            case 0x61 -> adc(rd(indx()));
            case 0x71 -> adc(rd(indy()));
            case 0xE9 -> adc(~imm() & 0xFF);
            case 0xE5 -> adc(~rd(zp()) & 0xFF);
            case 0xF5 -> adc(~rd(zpx()) & 0xFF);
            case 0xED -> adc(~rd(abs()) & 0xFF);
            case 0xFD -> adc(~rd(absx()) & 0xFF);
            case 0xF9 -> adc(~rd(absy()) & 0xFF);
            case 0xE1 -> adc(~rd(indx()) & 0xFF);
            case 0xF1 -> adc(~rd(indy()) & 0xFF);
            case 0xC9 -> cmp(a, imm());
            case 0xC5 -> cmp(a, rd(zp()));
            case 0xD5 -> cmp(a, rd(zpx()));
            case 0xCD -> cmp(a, rd(abs()));
            case 0xDD -> cmp(a, rd(absx()));
            case 0xD9 -> cmp(a, rd(absy()));
            case 0xC1 -> cmp(a, rd(indx()));
            case 0xD1 -> cmp(a, rd(indy()));
            case 0xE0 -> cmp(x, imm());
            case 0xE4 -> cmp(x, rd(zp()));
            case 0xEC -> cmp(x, abs());
            case 0xC0 -> cmp(y, imm());
            case 0xC4 -> cmp(y, rd(zp()));
            case 0xCC -> cmp(y, abs());
            case 0x24 -> { int m = rd(zp()); fZ = (a & m) == 0; fN = (m & 0x80) != 0; fV = (m & 0x40) != 0; }
            case 0x2C -> { int m = rd(abs()); fZ = (a & m) == 0; fN = (m & 0x80) != 0; fV = (m & 0x40) != 0; }
            case 0x0A -> { fC = (a & 0x80) != 0; a = (a << 1) & 0xFF; nz(a); }
            case 0x06 -> { int m = zp(); int t = rd(m); fC = (t & 0x80) != 0; t = (t << 1) & 0xFF; wr(m, t); nz(t); }
            case 0x16 -> { int m = zpx(); int t = rd(m); fC = (t & 0x80) != 0; t = (t << 1) & 0xFF; wr(m, t); nz(t); }
            case 0x0E -> { int m = abs(); int t = rd(m); fC = (t & 0x80) != 0; t = (t << 1) & 0xFF; wr(m, t); nz(t); }
            case 0x1E -> { int m = absx(); int t = rd(m); fC = (t & 0x80) != 0; t = (t << 1) & 0xFF; wr(m, t); nz(t); }
            case 0x4A -> { fC = (a & 1) != 0; a = (a >> 1) & 0xFF; nz(a); }
            case 0x46 -> { int m = zp(); int t = rd(m); fC = (t & 1) != 0; t = (t >> 1) & 0xFF; wr(m, t); nz(t); }
            case 0x56 -> { int m = zpx(); int t = rd(m); fC = (t & 1) != 0; t = (t >> 1) & 0xFF; wr(m, t); nz(t); }
            case 0x4E -> { int m = abs(); int t = rd(m); fC = (t & 1) != 0; t = (t >> 1) & 0xFF; wr(m, t); nz(t); }
            case 0x5E -> { int m = absx(); int t = rd(m); fC = (t & 1) != 0; t = (t >> 1) & 0xFF; wr(m, t); nz(t); }
            case 0x2A -> { int t = (a << 1) | (fC ? 1 : 0); fC = (a & 0x80) != 0; a = t & 0xFF; nz(a); }
            case 0x26 -> { int m = zp(); int t2 = rd(m); int t = ((t2 << 1) | (fC ? 1 : 0)) & 0xFF; fC = (t2 & 0x80) != 0; wr(m, t); nz(t); }
            case 0x36 -> { int m = zpx(); int t2 = rd(m); int t = ((t2 << 1) | (fC ? 1 : 0)) & 0xFF; fC = (t2 & 0x80) != 0; wr(m, t); nz(t); }
            case 0x2E -> { int m = abs(); int t2 = rd(m); int t = ((t2 << 1) | (fC ? 1 : 0)) & 0xFF; fC = (t2 & 0x80) != 0; wr(m, t); nz(t); }
            case 0x3E -> { int m = absx(); int t2 = rd(m); int t = ((t2 << 1) | (fC ? 1 : 0)) & 0xFF; fC = (t2 & 0x80) != 0; wr(m, t); nz(t); }
            case 0x6A -> { int t = (a >> 1) | (fC ? 0x80 : 0); fC = (a & 1) != 0; a = t & 0xFF; nz(a); }
            case 0x66 -> { int m = zp(); int t2 = rd(m); int t = ((t2 >> 1) | (fC ? 0x80 : 0)) & 0xFF; fC = (t2 & 1) != 0; wr(m, t); nz(t); }
            case 0x76 -> { int m = zpx(); int t2 = rd(m); int t = ((t2 >> 1) | (fC ? 0x80 : 0)) & 0xFF; fC = (t2 & 1) != 0; wr(m, t); nz(t); }
            case 0x6E -> { int m = abs(); int t2 = rd(m); int t = ((t2 >> 1) | (fC ? 0x80 : 0)) & 0xFF; fC = (t2 & 1) != 0; wr(m, t); nz(t); }
            case 0x7E -> { int m = absx(); int t2 = rd(m); int t = ((t2 >> 1) | (fC ? 0x80 : 0)) & 0xFF; fC = (t2 & 1) != 0; wr(m, t); nz(t); }
            case 0x4C -> pc = abs();
            case 0x6C -> { int p = abs(); pc = rd(p) | (rd((p & 0xFF00) | ((p + 1) & 0xFF)) << 8); }
            case 0x20 -> { int t = abs(); int ret = (pc - 1) & 0xFFFF; push(ret >> 8); push(ret & 0xFF); pc = t; }
            case 0x60 -> { int lo = pop(); int hi = pop(); pc = ((hi << 8) | lo) + 1 & 0xFFFF; }
            case 0x40 -> { int f = pop(); int lo = pop(); int hi = pop(); pc = (hi << 8) | lo;
                fC = (f & 1) != 0; fZ = (f & 2) != 0; fI = (f & 4) != 0; fD = (f & 8) != 0; fV = (f & 0x40) != 0; fN = (f & 0x80) != 0; }
            case 0x48 -> push(a);
            case 0x68 -> { a = pop(); nz(a); }
            case 0x08 -> push((fN ? 0x80 : 0) | (fV ? 0x40 : 0) | 0x20 | (fB ? 0x10 : 0) | (fD ? 8 : 0) | (fI ? 4 : 0) | (fZ ? 2 : 0) | (fC ? 1 : 0));
            case 0x28 -> { int f = pop(); fC = (f & 1) != 0; fZ = (f & 2) != 0; fI = (f & 4) != 0; fD = (f & 8) != 0; fV = (f & 0x40) != 0; fN = (f & 0x80) != 0; }
            case 0x10 -> { int t = rel(); if (!fN) pc = t; }
            case 0x30 -> { int t = rel(); if (fN) pc = t; }
            case 0x50 -> { int t = rel(); if (!fV) pc = t; }
            case 0x70 -> { int t = rel(); if (fV) pc = t; }
            case 0x90 -> { int t = rel(); if (!fC) pc = t; }
            case 0xB0 -> { int t = rel(); if (fC) pc = t; }
            case 0xD0 -> { int t = rel(); if (!fZ) pc = t; }
            case 0xF0 -> { int t = rel(); if (fZ) pc = t; }
            default -> throw new IllegalStateException("未实现操作码 "
                    + String.format("%02X", op) + " @pc=" + Integer.toHexString((pc - 1) & 0xFFFF));
        }
    }
}
