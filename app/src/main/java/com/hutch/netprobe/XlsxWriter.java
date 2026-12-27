package com.hutch.netprobe;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 极简 xlsx 生成器：多 Sheet、标题合并、表头配色、斑马纹、边框、列宽、冻结表头。
 * 只依赖 JDK，不引入 POI。
 */
public class XlsxWriter {

    // 单元格样式索引，对应 styles.xml 里 cellXfs 的顺序
    public static final int S_DEF = 0;
    public static final int S_TITLE = 1;
    public static final int S_SUB = 2;
    public static final int S_HEAD = 3;
    public static final int S_TEXT = 4;
    public static final int S_NUM = 5;
    public static final int S_INT = 6;
    public static final int S_OK = 7;
    public static final int S_BAD = 8;
    public static final int S_TEXT_Z = 9;
    public static final int S_NUM_Z = 10;
    public static final int S_INT_Z = 11;
    public static final int S_OK_Z = 12;
    public static final int S_BAD_Z = 13;
    public static final int S_NOTE = 14;
    public static final int S_SUM = 15;

    private final List<Sheet> sheets = new ArrayList<Sheet>();

    public Sheet addSheet(String name) {
        Sheet s = new Sheet(name);
        sheets.add(s);
        return s;
    }

    public byte[] toBytes() throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zip = new ZipOutputStream(bos);
        put(zip, "[Content_Types].xml", contentTypes());
        put(zip, "_rels/.rels", rootRels());
        put(zip, "xl/workbook.xml", workbook());
        put(zip, "xl/_rels/workbook.xml.rels", workbookRels());
        put(zip, "xl/styles.xml", styles());
        for (int i = 0; i < sheets.size(); i++) {
            put(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", sheets.get(i).xml());
        }
        zip.finish();
        zip.close();
        return bos.toByteArray();
    }

    public void save(String path) throws Exception {
        FileOutputStream fo = new FileOutputStream(path);
        fo.write(toBytes());
        fo.close();
    }

    private static void put(ZipOutputStream zip, String name, String data) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        byte[] b = data.getBytes("UTF-8");
        zip.write(b, 0, b.length);
        zip.closeEntry();
    }

    // ---------------- 包结构 ----------------

    private String contentTypes() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">");
        sb.append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>");
        sb.append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
        sb.append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>");
        sb.append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
        for (int i = 0; i < sheets.size(); i++) {
            sb.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
                    .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
        }
        sb.append("</Types>");
        return sb.toString();
    }

    private String rootRels() {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "</Relationships>";
    }

    private String workbook() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ");
        sb.append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
        sb.append("<sheets>");
        for (int i = 0; i < sheets.size(); i++) {
            sb.append("<sheet name=\"").append(esc(sheets.get(i).name)).append("\" sheetId=\"").append(i + 1)
                    .append("\" r:id=\"rId").append(i + 1).append("\"/>");
        }
        sb.append("</sheets></workbook>");
        return sb.toString();
    }

    private String workbookRels() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
        for (int i = 0; i < sheets.size(); i++) {
            sb.append("<Relationship Id=\"rId").append(i + 1)
                    .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                    .append(i + 1).append(".xml\"/>");
        }
        sb.append("<Relationship Id=\"rId").append(sheets.size() + 1)
                .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
        sb.append("</Relationships>");
        return sb.toString();
    }

    private String styles() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
        sb.append("<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");

        // 数字格式
        sb.append("<numFmts count=\"2\">");
        sb.append("<numFmt numFmtId=\"164\" formatCode=\"0.00\"/>");
        sb.append("<numFmt numFmtId=\"165\" formatCode=\"0\"/>");
        sb.append("</numFmts>");

        // 字体：0 常规 1 大标题 2 表头 3 小灰 4 粗体 5 绿 6 红 7 斑马常规
        sb.append("<fonts count=\"8\">");
        sb.append("<font><sz val=\"11\"/><color rgb=\"FF262626\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><b/><sz val=\"18\"/><color rgb=\"FF1F3864\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><sz val=\"9\"/><color rgb=\"FF8A9099\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><b/><sz val=\"11\"/><color rgb=\"FF1F3864\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><sz val=\"11\"/><color rgb=\"FF1E7E34\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><sz val=\"11\"/><color rgb=\"FFC62828\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("<font><sz val=\"10\"/><color rgb=\"FF8A9099\"/><name val=\"Microsoft YaHei\"/></font>");
        sb.append("</fonts>");

        // 填充：0 无 1 gray125 2 表头蓝 3 斑马浅蓝 4 汇总浅蓝
        sb.append("<fills count=\"5\">");
        sb.append("<fill><patternFill patternType=\"none\"/></fill>");
        sb.append("<fill><patternFill patternType=\"gray125\"/></fill>");
        sb.append("<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF0B5FFF\"/><bgColor indexed=\"64\"/></patternFill></fill>");
        sb.append("<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF4F7FB\"/><bgColor indexed=\"64\"/></patternFill></fill>");
        sb.append("<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE8EEFB\"/><bgColor indexed=\"64\"/></patternFill></fill>");
        sb.append("</fills>");

        // 边框：0 无 1 细灰
        sb.append("<borders count=\"2\">");
        sb.append("<border><left/><right/><top/><bottom/><diagonal/></border>");
        sb.append("<border>");
        sb.append("<left style=\"thin\"><color rgb=\"FFD9DEE7\"/></left>");
        sb.append("<right style=\"thin\"><color rgb=\"FFD9DEE7\"/></right>");
        sb.append("<top style=\"thin\"><color rgb=\"FFD9DEE7\"/></top>");
        sb.append("<bottom style=\"thin\"><color rgb=\"FFD9DEE7\"/></bottom>");
        sb.append("<diagonal/></border>");
        sb.append("</borders>");

        sb.append("<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>");

        // cellXfs 顺序必须与常量一致
        sb.append("<cellXfs count=\"16\">");
        sb.append("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>");                                            // 0 默认
        sb.append("<xf numFmtId=\"0\" fontId=\"1\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"); // 1 标题
        sb.append("<xf numFmtId=\"0\" fontId=\"3\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\"/></xf>"); // 2 副标题
        sb.append("<xf numFmtId=\"0\" fontId=\"2\" fillId=\"2\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"); // 3 表头
        sb.append("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 4 文本
        sb.append("<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"); // 5 两位小数
        sb.append("<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"); // 6 整数
        sb.append("<xf numFmtId=\"0\" fontId=\"5\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 7 OK
        sb.append("<xf numFmtId=\"0\" fontId=\"6\" fillId=\"0\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 8 失败
        sb.append("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 9 斑马文本
        sb.append("<xf numFmtId=\"164\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"); // 10 斑马小数
        sb.append("<xf numFmtId=\"165\" fontId=\"0\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyNumberFormat=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>"); // 11 斑马整数
        sb.append("<xf numFmtId=\"0\" fontId=\"5\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 12 斑马OK
        sb.append("<xf numFmtId=\"0\" fontId=\"6\" fillId=\"3\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 13 斑马失败
        sb.append("<xf numFmtId=\"0\" fontId=\"7\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\" wrapText=\"1\"/></xf>"); // 14 备注
        sb.append("<xf numFmtId=\"0\" fontId=\"4\" fillId=\"4\" borderId=\"1\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"><alignment horizontal=\"left\" vertical=\"center\"/></xf>"); // 15 汇总
        sb.append("</cellXfs>");

        sb.append("<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>");
        sb.append("</styleSheet>");
        return sb.toString();
    }

    // ---------------- Sheet ----------------

    public static class Sheet {
        private final String name;
        private final List<int[]> widths = new ArrayList<int[]>();
        private final List<RowData> rows = new ArrayList<RowData>();
        private final List<int[]> merges = new ArrayList<int[]>();
        private int freezeRows = 0;
        private int zebraIndex = 0;
        private int zebraBase = -1;   // 第一行数据行之后开始斑马
        private int maxCol = 7;       // 整行合并的最后一列（0 基）

        public Sheet(String name) {
            this.name = name.length() > 31 ? name.substring(0, 31) : name;
        }

        /** 整行合并到第 c 列（0 基），用于多区块单表 */
        public Sheet span(int c) {
            maxCol = c;
            return this;
        }

        /** 冻结前 n 行 */
        public Sheet freezeTop(int n) {
            freezeRows = n;
            return this;
        }

        /** 区块标题：整行深蓝底白字，用于一张表里分项目 */
        public Sheet block(String text) {
            RowData r = new RowData(26);
            r.cells.add(new Cell(text, S_HEAD));
            rows.add(r);
            merges.add(new int[]{rows.size() - 1, 0, rows.size() - 1, maxCol});
            return this;
        }

        /** 键值行：A 列标签，B 到第 4 列合并放值（紧凑，不像整行合并那样空） */
        public Sheet kv(String key, Object val) {
            RowData r = new RowData(22);
            r.cells.add(new Cell(key, S_TEXT));
            String sv;
            if (val instanceof Number) {
                double d = ((Number) val).doubleValue();
                boolean isInt = (val instanceof Integer) || (val instanceof Long);
                sv = isInt ? String.valueOf((long) d)
                        : String.format(java.util.Locale.US, "%.2f", d);
            } else {
                sv = val == null ? "-" : String.valueOf(val);
            }
            int stl = S_TEXT;
            if ("OK".equals(sv)) stl = S_OK;
            else if (sv.startsWith("失败") || "超时".equals(sv)) stl = S_BAD;
            r.cells.add(new Cell(sv, stl));
            rows.add(r);
            int last = rows.size() - 1;
            int end = Math.min(maxCol, 3);
            if (end > 1) merges.add(new int[]{last, 1, last, end});
            return this;
        }

        /** 设置列宽，单位约等于字符数 */
        public Sheet widths(int... w) {
            for (int i = 0; i < w.length; i++) widths.add(new int[]{i + 1, w[i]});
            return this;
        }

        /** 大标题，横向合并到最后一列 */
        public Sheet title(String text) {
            RowData r = new RowData(30);
            r.cells.add(new Cell(text, S_TITLE));
            rows.add(r);
            merges.add(new int[]{rows.size() - 1, 0, rows.size() - 1, maxCol});
            return this;
        }

        /** 副标题（时间、设备等），合并整行 */
        public Sheet sub(String text) {
            RowData r = new RowData(18);
            r.cells.add(new Cell(text, S_SUB));
            rows.add(r);
            merges.add(new int[]{rows.size() - 1, 0, rows.size() - 1, maxCol});
            return this;
        }

        public Sheet head(String... cols) {
            RowData r = new RowData(24);
            for (String c : cols) r.cells.add(new Cell(c, S_HEAD));
            rows.add(r);
            if (freezeRows == 0) freezeRows = rows.size();
            zebraIndex = 0;
            zebraBase = rows.size();
            return this;
        }

        /** 数据行：数值自动右对齐两位小数，整数值自动取整，OK/失败自动上色，交替斑马纹 */
        public Sheet row(Object... vals) {
            boolean z = (zebraIndex % 2) == 1;
            RowData r = new RowData(20);
            for (Object v : vals) {
                if (v == null) {
                    r.cells.add(new Cell("", z ? S_TEXT_Z : S_TEXT));
                } else if (v instanceof Number) {
                    double d = ((Number) v).doubleValue();
                    boolean isInt = (v instanceof Integer) || (v instanceof Long);
                    r.cells.add(new Cell(d, isInt ? (z ? S_INT_Z : S_INT) : (z ? S_NUM_Z : S_NUM)));
                } else {
                    String s = String.valueOf(v);
                    int st;
                    if ("OK".equals(s) || "正常".equals(s)) st = z ? S_OK_Z : S_OK;
                    else if (s.startsWith("失败") || "超时".equals(s) || "不可用".equals(s)) st = z ? S_BAD_Z : S_BAD;
                    else st = z ? S_TEXT_Z : S_TEXT;
                    r.cells.add(new Cell(s, st));
                }
            }
            rows.add(r);
            zebraIndex++;
            return this;
        }

        public Sheet blank() {
            rows.add(new RowData(10));
            return this;
        }

        /** 汇总条：合并整行，浅蓝底粗体 */
        public Sheet stat(String text) {
            RowData r = new RowData(24);
            r.cells.add(new Cell(text, S_SUM));
            rows.add(r);
            merges.add(new int[]{rows.size() - 1, 0, rows.size() - 1, maxCol});
            return this;
        }

        public Sheet sum(String... vals) {
            RowData r = new RowData(22);
            for (int i = 0; i < vals.length; i++) {
                String v = vals[i];
                int st = i == 0 ? S_SUM : S_SUM;
                r.cells.add(new Cell(v, st));
            }
            rows.add(r);
            return this;
        }

        public Sheet note(String text) {
            RowData r = new RowData(40);
            r.cells.add(new Cell(text, S_NOTE));
            rows.add(r);
            merges.add(new int[]{rows.size() - 1, 0, rows.size() - 1, maxCol});
            return this;
        }

        String xml() {
            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
            sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
            sb.append("<sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>");
            sb.append("<sheetViews><sheetView workbookViewId=\"0\" showGridLines=\"0\">");
            if (freezeRows > 0) {
                sb.append("<pane ySplit=\"").append(freezeRows).append("\" topLeftCell=\"A").append(freezeRows + 1)
                        .append("\" activePane=\"bottomLeft\" state=\"frozen\"/>");
            }
            sb.append("</sheetView></sheetViews>");
            sb.append("<sheetFormatPr defaultRowHeight=\"16.5\"/>");

            if (!widths.isEmpty()) {
                sb.append("<cols>");
                for (int[] w : widths) {
                    sb.append("<col min=\"").append(w[0]).append("\" max=\"").append(w[0])
                            .append("\" width=\"").append(w[1]).append("\" customWidth=\"1\"/>");
                }
                sb.append("</cols>");
            }

            sb.append("<sheetData>");
            for (int ri = 0; ri < rows.size(); ri++) {
                RowData r = rows.get(ri);
                sb.append("<row r=\"").append(ri + 1).append("\" ht=\"").append(r.height)
                        .append("\" customHeight=\"1\">");
                for (int ci = 0; ci < r.cells.size(); ci++) {
                    Cell c = r.cells.get(ci);
                    String ref = colName(ci) + (ri + 1);
                    if (c.isNum) {
                        sb.append("<c r=\"").append(ref).append("\" s=\"").append(c.style).append("\">");
                        sb.append("<v>").append(num(c.num)).append("</v></c>");
                    } else {
                        sb.append("<c r=\"").append(ref).append("\" s=\"").append(c.style)
                                .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                                .append(esc(c.text)).append("</t></is></c>");
                    }
                }
                sb.append("</row>");
            }
            sb.append("</sheetData>");

            if (!merges.isEmpty()) {
                sb.append("<mergeCells count=\"").append(merges.size()).append("\">");
                for (int[] m : merges) {
                    sb.append("<mergeCell ref=\"").append(colName(m[1])).append(m[0] + 1).append(":")
                            .append(colName(m[3])).append(m[2] + 1).append("\"/>");
                }
                sb.append("</mergeCells>");
            }

            sb.append("<pageMargins left=\"0.4\" right=\"0.4\" top=\"0.5\" bottom=\"0.5\" header=\"0.3\" footer=\"0.3\"/>");
            sb.append("</worksheet>");
            return sb.toString();
        }
    }

    private static class RowData {
        final int height;
        final List<Cell> cells = new ArrayList<Cell>();

        RowData(int height) {
            this.height = height;
        }
    }

    private static class Cell {
        String text = "";
        double num = 0;
        boolean isNum = false;
        int style;

        Cell(String t, int s) {
            text = t == null ? "" : t;
            style = s;
        }

        Cell(double n, int s) {
            num = n;
            isNum = true;
            style = s;
        }
    }

    private static String num(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return String.valueOf((long) d);
        }
        return String.format(java.util.Locale.US, "%.4f", d);
    }

    private static String colName(int idx) {
        StringBuilder sb = new StringBuilder();
        int n = idx;
        while (true) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
            if (n < 0) break;
        }
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\n': sb.append("&#10;"); break;
                case '\r': break;
                default:
                    if (c < 0x20 && c != '\t') break;
                    sb.append(c);
            }
        }
        return sb.toString();
    }
}
