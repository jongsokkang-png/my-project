package app.twinfile;

import java.util.ArrayList;
import java.util.LinkedHashMap;

final class Json {
    private int i;
    private final String s;

    private Json(String str) {
        this.s = str;
    }

    static Object parse(String str) {
        return new Json(str).val();
    }

    private void ws() {
        while (this.i < this.s.length() && this.s.charAt(this.i) <= ' ') {
            this.i++;
        }
    }

    private Object val() {
        String str;
        int i;
        String str2;
        int i2;
        ws();
        char charAt = this.s.charAt(this.i);
        if (charAt == '{') {
            LinkedHashMap linkedHashMap = new LinkedHashMap();
            this.i++;
            ws();
            if (this.s.charAt(this.i) == '}') {
                this.i++;
                return linkedHashMap;
            }
            do {
                ws();
                String str3 = str();
                ws();
                this.i++;
                linkedHashMap.put(str3, val());
                ws();
                str2 = this.s;
                i2 = this.i;
                this.i = i2 + 1;
            } while (str2.charAt(i2) != '}');
            return linkedHashMap;
        }
        if (charAt == '[') {
            ArrayList arrayList = new ArrayList();
            this.i++;
            ws();
            if (this.s.charAt(this.i) == ']') {
                this.i++;
                return arrayList;
            }
            do {
                arrayList.add(val());
                ws();
                str = this.s;
                i = this.i;
                this.i = i + 1;
            } while (str.charAt(i) != ']');
            return arrayList;
        }
        if (charAt == '\"') {
            return str();
        }
        if (this.s.startsWith("true", this.i)) {
            this.i += 4;
            return Boolean.TRUE;
        }
        if (this.s.startsWith("false", this.i)) {
            this.i += 5;
            return Boolean.FALSE;
        }
        if (this.s.startsWith("null", this.i)) {
            this.i += 4;
            return null;
        }
        int i3 = this.i;
        while (this.i < this.s.length() && "+-.eE0123456789".indexOf(this.s.charAt(this.i)) >= 0) {
            this.i++;
        }
        return Double.valueOf(this.s.substring(i3, this.i));
    }

    private String str() {
        StringBuilder sb = new StringBuilder();
        this.i++;
        while (true) {
            String str = this.s;
            int i = this.i;
            this.i = i + 1;
            char charAt = str.charAt(i);
            if (charAt != '\"') {
                if (charAt == '\\') {
                    String str2 = this.s;
                    int i2 = this.i;
                    this.i = i2 + 1;
                    char charAt2 = str2.charAt(i2);
                    switch (charAt2) {
                        case 'b':
                            sb.append('\b');
                            break;
                        case 'f':
                            sb.append('\f');
                            break;
                        case 'n':
                            sb.append('\n');
                            break;
                        case 'r':
                            sb.append('\r');
                            break;
                        case 't':
                            sb.append('\t');
                            break;
                        case 'u':
                            sb.append((char) Integer.parseInt(this.s.substring(this.i, this.i + 4), 16));
                            this.i += 4;
                            break;
                        default:
                            sb.append(charAt2);
                            break;
                    }
                } else {
                    sb.append(charAt);
                }
            } else {
                return sb.toString();
            }
        }
    }
}
