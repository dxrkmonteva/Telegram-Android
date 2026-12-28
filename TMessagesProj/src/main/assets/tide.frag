#version 300 es
// Tide v4 flask: ray path through a hollow glass sphere with water, refracting the real chat behind the button.
// Physics (level, tilt, waves, column, droplets, bubbles) comes from TideView. Output is premultiplied alpha;
// colour with zero alpha is additive light.
precision highp float;

uniform vec2 u_res;
uniform vec4 u_geo;      // cx, cy, R, yc (surface centre y), px, y down
uniform vec3 u_light;
uniform vec3 u_base;
uniform vec3 u_deep;
uniform vec4 u_fx;       // time, glint, ringT, armed
uniform vec4 u_blob;     // x, y, r, pulse
uniform vec4 u_bbox;     // liquid bounds
uniform float u_level;   // 0 = empty
uniform float u_dp;
uniform float u_slope;   // dy/dx of the surface, y down
uniform float u_idle;    // 0..1, how calm / empty the glass is
uniform float u_hasBg;
uniform sampler2D u_bg;  // snapshot of the chat under this view
uniform int u_pn;
uniform int u_cn;
uniform float u_ys[37];
uniform vec3 u_p[96];
uniform vec3 u_c[10];
uniform vec3 u_b[6];
out vec4 o;

const float RI = 0.925;
const float N_G = 1.5;
const float N_W = 1.333;
const float BG_Z = -1.7;
const vec3 SIGMA = vec3(0.8, 0.26, 0.09);
vec3 LD;
float T;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }

float vn(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

float sq(float x) { return x * x; }

float sdBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec3 env(vec3 r) {
    vec3 c = mix(vec3(0.012, 0.016, 0.026), vec3(0.075, 0.11, 0.17), clamp(r.y * 0.5 + 0.5, 0.0, 1.0));
    float vis = smoothstep(-0.35, 0.1, r.z);
    float b1 = sdBox(r.xy - LD.xy, vec2(0.3, 0.17), 0.06);
    vec2 wq = (r.xy - LD.xy) / vec2(0.3, 0.17);
    float bars = 1.0 - 0.85 * ((1.0 - smoothstep(0.02, 0.06, abs(wq.x))) + (1.0 - smoothstep(0.02, 0.06, abs(wq.y))));
    c += vec3(1.0, 0.96, 0.9) * 2.6 * max(bars, 0.0) * (1.0 - smoothstep(-0.03, 0.1, b1)) * vis;
    c += vec3(1.0, 0.9, 0.8) * 0.5 * exp(-dot(r.xy - LD.xy, r.xy - LD.xy) * 6.0) * vis;
    float b2 = sdBox(r.xy - vec2(0.74, -0.05), vec2(0.045, 0.52), 0.04);
    c += vec3(0.55, 0.8, 1.0) * 1.5 * (1.0 - smoothstep(-0.02, 0.06, b2)) * vis;
    vec2 l2 = vec2(0.62 + 0.15 * sin(T * 0.4), -0.2 + 0.2 * cos(T * 0.33));
    c += vec3(0.5, 0.75, 1.0) * 1.3 * exp(-dot(r.xy - l2, r.xy - l2) * 22.0) * vis;
    float b3 = sdBox(r.xy - vec2(0.25, -0.72), vec2(0.36, 0.04), 0.03);
    c += vec3(1.0, 0.6, 0.35) * 0.45 * (1.0 - smoothstep(-0.02, 0.08, b3)) * vis;
    return c;
}

// shadow of the flask on the chat (q in flask units, y up)
float tableShade(vec2 q) {
    vec2 off = -LD.xy / LD.z * 0.28;
    return 0.42 * (1.0 - smoothstep(0.7, 1.2, length(q - off)));
}

// focused light under the flask, red/green/blue focus at slightly different distances
vec3 tableLight(vec2 q, float lvl) {
    vec2 off = -LD.xy / LD.z * 0.28;
    vec3 v;
    for (int i = 0; i < 3; i++) {
        vec2 sc = q - off * (1.5 + 0.12 * float(i));
        float r = length(sc);
        float shimmer = 0.85 + 0.15 * sin(T * 2.1 + sc.x * 13.0) * sin(T * 1.7 + sc.y * 11.0);
        v[i] = (exp(-r * r * 20.0) * 0.8 + exp(-sq((r - 0.55) * 8.0)) * 0.35) * shimmer * (0.2 + 0.7 * lvl);
    }
    float rr = length(q);
    float glow = exp(-rr * rr * 0.9) * smoothstep(0.95, 1.15, rr);
    return v * vec3(0.45, 0.8, 1.15) * 0.6 + u_base * glow * (0.12 + 0.2 * lvl);
}

// the chat at flask position q
vec3 chatAt(vec2 q, float lvl) {
    vec2 px = u_geo.xy + vec2(q.x, -q.y) * u_geo.z;
    vec3 col = u_hasBg > 0.5 ? texture(u_bg, px / u_res).rgb : mix(u_deep, u_base, 0.25) * 0.35;
    return col * (1.0 - tableShade(q)) + tableLight(q, lvl);
}

vec3 bgChroma(vec2 q, float lvl, float disp) {
    vec2 j = vec2(0.012, 0.007);
    return vec3(chatAt(q * (1.0 + disp) + j, lvl).r, chatAt(q, lvl).g, chatAt(q * (1.0 - disp) - j, lvl).b);
}

float sph(vec3 ro, vec3 d, float r, float farSide) {
    float b = dot(ro, d);
    float h = b * b - (dot(ro, ro) - r * r);
    if (h < 0.0) return -1.0;
    return farSide > 0.5 ? -b + sqrt(h) : -b - sqrt(h);
}

float schlick(float c) { return 0.04 + 0.96 * pow(1.0 - clamp(c, 0.0, 1.0), 5.0); }

// real wave field from the simulation: height above the tilted plane, flask units, y up
float waveAt(float x) {
    float fx = clamp((x + 1.0) * 0.5, 0.0, 1.0) * 36.0;
    int i = int(min(floor(fx), 35.0));
    float v = mix(u_ys[i], u_ys[i + 1], fx - float(i));
    return -(v - (u_geo.w + u_slope * x * u_geo.z)) / u_geo.z;
}

vec4 over(vec4 s, vec4 d) { return s + d * (1.0 - s.a); }

void main() {
    vec2 px = vec2(gl_FragCoord.x, u_res.y - gl_FragCoord.y);   // y down, like TideView
    float dp = u_dp;
    vec2 C = u_geo.xy;
    float R = u_geo.z;
    T = u_fx.x;
    vec2 p = vec2(px.x - C.x, C.y - px.y) / R;                  // flask space, y up
    float rl = length(p);

    bool nearLiquid = u_pn + u_cn > 0 && px.x > u_bbox.x && px.x < u_bbox.z && px.y > u_bbox.y && px.y < u_bbox.w;
    if (rl > 3.0 && !nearLiquid) { o = vec4(0.0); return; }

    LD = normalize(vec3(-0.55 + 0.45 * sin(T * 0.55) + u_slope * 0.4, 0.55 + 0.25 * cos(T * 0.43), 0.62));
    vec3 H0 = normalize(LD + vec3(0.0, 0.0, 1.0));
    float slope = -u_slope;                                     // y up
    float base = clamp((C.y - u_geo.w) / R, -RI * 0.98, RI * 0.98);
    float lvl = clamp((base + RI) / (2.0 * RI), 0.0, 1.0);
    bool hasWater = u_level > 0.5;
    float edgeFade = smoothstep(0.0, 8.0 * dp, min(min(px.x, u_res.x - px.x), u_res.y - px.y));

    vec4 acc = vec4(0.0);

    // ------------------------------------------------------------ light around the flask
    if (rl > 1.0 - 1.5 / R) {
        float near = (1.0 - smoothstep(1.6, 3.0, rl)) * edgeFade;
        acc = vec4(tableLight(p, lvl) * near, tableShade(p) * near);
        // volumetric shafts and dust drifting in them
        vec2 rv = p - LD.xy * 4.0;
        float ang = atan(rv.y, rv.x);
        float shafts = pow(vn(vec2(ang * 22.0, T * 0.12)) * 0.65 + vn(vec2(ang * 58.0 + 4.0, -T * 0.2)) * 0.35, 3.0);
        acc.rgb += vec3(1.0, 0.93, 0.82) * shafts * near * 0.05;
        vec2 dg = px / (11.0 * dp) + vec2(T * 0.12, -T * 0.08);
        vec2 di = floor(dg);
        vec2 df = fract(dg) - 0.5 - (vec2(hash(di + 2.0), hash(di + 5.0)) - 0.5) * 0.5;
        float mote = (1.0 - smoothstep(0.0, 0.11, length(df))) * step(0.9, hash(di)) * (0.5 + 0.5 * sin(T * 2.0 + hash(di) * 40.0));
        acc.rgb += vec3(1.0, 0.95, 0.85) * mote * near * (0.08 + 1.0 * shafts);
    }

    // ------------------------------------------------------------ ray through the flask
    if (rl < 1.0) {
        vec3 ro = vec3(p, 2.0);
        vec3 d = vec3(0.0, 0.0, -1.0);
        float t0 = sph(ro, d, 1.0, 0.0);
        vec3 n0 = normalize(ro + d * t0);
        float F0 = schlick(dot(-d, n0));
        vec3 reflOut = env(reflect(d, n0));
        ro = ro + d * t0;
        d = refract(d, n0, 1.0 / N_G);

        vec3 add = vec3(0.0);
        float waterLen = 0.0;
        float tIn = sph(ro, d, RI, 0.0);
        float meniscus = 0.0;
        float foam = 0.0;
        float waterFront = 0.0;
        float depthFront = 0.0;

        if (tIn > 0.0) {
            vec3 P1 = ro + d * tIn;
            vec3 n1 = normalize(P1);
            float plY = base + slope * P1.x + waveAt(P1.x);   // the wave field already carries the meniscus
            bool water = hasWater && P1.y < plY;
            float dist = P1.y - plY;
            waterFront = water ? 1.0 : 0.0;
            depthFront = clamp((plY - P1.y) / (2.0 * RI), 0.0, 1.0);
            if (hasWater) {
                meniscus = exp(-dist * dist / 0.0006);
                float fbands = 0.35 + 0.65 * vn(vec2(P1.x * 28.0 + T * 0.5, 1.0 + T * 0.3));
                float fbub = step(0.8, hash(floor(vec2(P1.x * 30.0, dist * 30.0)))) * exp(-dist * dist / 0.0035);
                float stir = clamp(abs(slope) * 2.0 + abs(waveAt(P1.x)) * 8.0, 0.0, 1.0);
                foam = (exp(-dist * dist / 0.0012) * fbands * 0.8 + fbub * 0.9) * (0.25 + 0.75 * stir);
            }
            float n2 = water ? N_W : 1.0;
            vec3 dn = refract(d, n1, N_G / n2);
            if (dot(dn, dn) < 0.001) dn = reflect(d, n1);
            add += env(reflect(d, n1)) * schlick(dot(-d, n1)) * 0.5 * (water ? 0.35 : 1.0);
            d = dn;
            ro = P1;

            float den = d.y - slope * d.x;
            float tB = sph(ro, d, RI, 1.0);
            if (hasWater && abs(den) > 0.0001) {
                float tP = (base + slope * ro.x - ro.y) / den;
                if (tP > 0.002 && tP < tB) {
                    vec3 Ph = ro + d * tP;
                    float dw = (waveAt(Ph.x + 0.06) - waveAt(Ph.x - 0.06)) / 0.12;
                    vec3 nS = normalize(vec3(-(slope + dw), 1.0, 0.05 * sin(Ph.z * 7.0 + T * 1.7)));
                    if (water) {
                        waterLen += tP;
                        vec3 rr = refract(d, -nS, N_W);
                        if (dot(rr, rr) < 0.001) {
                            d = reflect(d, -nS);
                            add += vec3(0.04, 0.1, 0.16);
                        } else {
                            d = rr;
                            water = false;
                        }
                    } else {
                        vec3 rr = refract(d, nS, 1.0 / N_W);
                        if (dot(rr, rr) > 0.001) { d = rr; water = true; }
                    }
                    ro = Ph;
                    tB = sph(ro, d, RI, 1.0);
                }
            }
            tB = max(tB, 0.0);
            if (water) waterLen += tB;
            vec3 P3 = ro + d * tB;
            vec3 n3 = -normalize(P3);
            float nm = water ? N_W : 1.0;
            float Fi = schlick(-dot(d, n3));
            vec3 rb = reflect(d, n3);
            add += env(rb) * Fi * 0.4;
            float tF = sph(P3, rb, RI, 1.0);
            if (tF > 0.0) {
                vec3 P5 = P3 + rb * tF;
                vec3 d5 = refract(rb, -normalize(P5), nm / N_G);
                if (dot(d5, d5) > 0.001) {
                    float t6 = sph(P5, d5, 1.0, 1.0);
                    vec3 d6 = refract(d5, -normalize(P5 + d5 * max(t6, 0.0)), N_G);
                    if (dot(d6, d6) > 0.001) add += env(d6) * Fi * (1.0 - Fi) * 0.9 * (water ? exp(-SIGMA * 0.5) : vec3(1.0));
                }
            }
            float cs = dot(normalize(d), -LD);
            float hg = (1.0 - 0.3025) / pow(1.3025 - 1.1 * cs, 1.5) * 0.08;
            add += vec3(0.1, 0.5, 0.95) * (1.0 - exp(-waterLen * 1.2)) * hg * 0.8;
            vec3 dg3 = refract(d, n3, nm / N_G);
            if (dot(dg3, dg3) > 0.001) d = dg3;
            ro = P3;
        }
        float t4 = sph(ro, d, 1.0, 1.0);
        vec3 P4 = ro + d * max(t4, 0.0);
        vec3 d4 = refract(d, -normalize(P4), N_G);
        if (dot(d4, d4) > 0.001) d = d4;
        ro = P4;

        float tz = (BG_Z - ro.z) / min(d.z, -0.05);
        vec2 q = ro.xy + d.xy * tz;

        // wet beads on the glass
        vec2 gp = p * 7.0;
        vec2 cell = floor(gp);
        vec2 jit = (vec2(hash(cell + 1.3), hash(cell + 8.1)) - 0.5) * 0.4;
        vec2 bq = (fract(gp) - 0.5 - jit) / (0.1 + 0.18 * hash(cell + 5.5));
        float bl = length(bq);
        float inB = step(0.64, hash(cell + 3.7)) * step(rl, 0.9) * (1.0 - smoothstep(0.9, 1.0, bl));
        vec3 bn = vec3(bq, sqrt(max(1.0 - bl * bl, 0.0)));
        q -= bn.xy * 0.16 * inB;
        // drops running down the wall with thin wet trails
        float rainB = 0.0;
        vec3 rn = vec3(0.0, 0.0, 1.0);
        float trail = 0.0;
        for (int k = 0; k < 2; k++) {
            float fk = float(k);
            float sc = k == 0 ? 9.0 : 14.0;
            float cxk = floor(p.x * sc + fk * 3.0);
            float fxk = (fract(p.x * sc + fk * 3.0) - 0.5) / sc;
            float hk = hash(vec2(cxk, fk + 0.5));
            float act = step(0.55, hk) * step(rl, 0.92);
            float jx = (hash(vec2(cxk, 9.1 + fk)) - 0.5) * 0.4 / sc;
            float y0 = 1.0 - fract(T * (0.05 + 0.1 * hash(vec2(cxk, 2.2))) + hk * 7.0) * 2.4;
            vec2 dd = vec2(fxk - jx, (p.y - y0) * 0.8);
            float l = length(dd) / (0.036 + 0.012 * hash(vec2(cxk, 4.4)));
            float head = act * (1.0 - smoothstep(0.9, 1.0, l));
            if (head > rainB) {
                rainB = head;
                rn = vec3(dd / 0.042, sqrt(max(1.0 - l * l, 0.0)));
            }
            float above = p.y - y0;
            float tw = 1.0 - smoothstep(0.004, 0.012, abs(fxk - jx));
            trail = max(trail, act * tw * step(0.0, above) * (1.0 - smoothstep(0.0, 0.7, above)));
        }
        q -= rn.xy * 0.14 * rainB;

        vec3 lens = bgChroma(q, lvl, 0.03);
        lens *= exp(-SIGMA * waterLen);
        lens += mix(u_deep, u_base, 0.6) * (1.0 - exp(-waterLen * 0.9)) * 0.5;

        float cx2 = p.x * 11.0, cy2 = p.y * 9.0;
        float c1 = sin(cx2 + T * 1.3 + sin(cy2 + T)) * sin(cy2 * 1.1 - T * 1.1 + sin(cx2 * 0.7 - T * 0.7));
        lens += vec3(0.4, 0.8, 1.0) * smoothstep(0.4, 1.0, c1) * waterFront * (0.05 + 0.3 * depthFront) * 0.6;

        for (int b = 0; b < 6; b++) {
            if (u_b[b].z <= 0.0) continue;
            vec2 bp = vec2(u_b[b].x - C.x, C.y - u_b[b].y) / R;
            float br = u_b[b].z / R;
            float ring = exp(-sq((length(p - bp) - br) / (br * 0.32)));
            float hl = exp(-sq(length(p - bp + vec2(br * 0.35, -br * 0.35)) / (br * 0.34)));
            lens += (vec3(0.55, 0.85, 1.0) * ring * 0.55 + vec3(1.0) * hl * 0.7) * waterFront;
        }

        lens += vec3(0.92, 0.97, 1.0) * foam * 0.6;
        lens += vec3(0.75, 0.95, 1.0) * meniscus * 0.8;
        lens += mix(u_base, u_light, 0.4) * waterFront * (1.0 - smoothstep(0.0, 0.2, depthFront)) * 0.22;

        float breathe = 1.0 + u_idle * 0.35 * sin(T * 1.6);
        float gl1 = (pow(max(dot(n0, H0), 0.0), 700.0) * 6.0 + pow(max(dot(n0, H0), 0.0), 60.0) * 0.35) * breathe;
        float gl2 = pow(max(dot(vec3(-n0.x, -n0.y, n0.z), H0), 0.0), 220.0) * 1.4;
        vec3 H2 = normalize(vec3(0.62, -0.2, 1.75));
        gl2 += pow(max(dot(n0, H2), 0.0), 500.0) * 3.0;
        float halo = exp(-dot(p - H0.xy, p - H0.xy) / 0.045) * 0.22 * breathe;
        vec2 sg = floor((p + vec2(T * 0.02, 0.0)) * 20.0);
        float spk = step(0.975, hash(sg + floor(T * 3.0))) * waterFront * (1.0 - smoothstep(0.0, 0.3, depthFront));
        add += vec3(1.0, 0.97, 0.92) * (gl1 + gl2) + vec3(0.8, 0.9, 1.0) * halo + vec3(0.9, 0.97, 1.0) * spk * 0.45;
        add += vec3(1.0, 0.98, 0.94) * pow(max(dot(rn, H0), 0.0), 30.0) * rainB * 0.9;
        lens *= 1.0 - 0.3 * rainB * smoothstep(0.55, 1.0, length(rn.xy)) - 0.08 * trail;
        add += vec3(0.8, 0.9, 1.0) * trail * 0.07;
        add += vec3(1.0, 0.98, 0.94) * pow(max(dot(bn, H0), 0.0), 30.0) * inB * 0.9;
        add += vec3(0.3, 0.55, 0.8) * pow(max(dot(bn, vec3(-H0.xy, H0.z)), 0.0), 12.0) * inB * 0.25;
        lens *= 1.0 - 0.35 * inB * smoothstep(0.55, 1.0, bl);
        // glint running along the surface after an impact
        if (u_fx.y > 0.0) add += vec3(1.0) * exp(-sq((p.x - (0.5 - u_fx.y) * 1.4) / 0.2)) * meniscus * u_fx.y * 0.8;

        float cv = n0.z;
        vec3 film = 0.5 + 0.5 * cos(6.2832 * (vec3(0.0, 0.33, 0.67) + cv * 1.8 + 0.3 * vn(p * 4.0)));
        add += film * pow(1.0 - cv, 3.0) * 0.2;
        float smudge = vn(p * 5.0 + 3.0) * vn(p * 13.0 - 1.0);
        vec3 inner = lens * (1.0 - F0) + reflOut * F0 * (0.6 + 1.1 * smudge) + add;
        inner += vec3(0.7, 0.8, 0.95) * smudge * 0.05 * smoothstep(0.2, 0.9, rl);
        inner *= 1.0 - 0.35 * smoothstep(0.82, 1.0, rl);
        inner += vec3(0.7, 0.88, 1.0) * pow(smoothstep(0.93, 0.995, rl), 2.0) * (u_fx.w > 0.5 ? 0.85 : 0.4);
        inner = clamp((inner * (2.51 * inner + 0.03)) / (inner * (2.43 * inner + 0.59) + 0.14), 0.0, 1.0);
        float edge = 1.0 - smoothstep(1.0 - 1.4 / R, 1.0, rl);
        acc = over(vec4(inner * edge, edge), acc);
    }

    // ------------------------------------------------------------ liquid outside: column, blob, droplets
    if (nearLiquid) {
        float f = 0.0;
        vec2 gr = vec2(0.0);
        for (int i = 0; i < 9; i++) {
            if (i >= u_cn - 1) break;
            vec3 A = u_c[i];
            vec3 B = u_c[i + 1];
            vec2 ba = B.xy - A.xy;
            float h = clamp(dot(px - A.xy, ba) / max(dot(ba, ba), 0.001), 0.0, 1.0);
            vec2 d = px - (A.xy + ba * h);
            float r = mix(A.z, B.z, h);
            float dd = dot(d, d) + 1.0;
            float k = r * r / dd;
            if (k > f) { f = k; gr = -2.0 * k * d / dd; }
        }
        for (int i = 0; i < 96; i++) {
            if (i >= u_pn) break;
            vec3 c = u_p[i];
            vec2 d = px - c.xy;
            float dd = dot(d, d) + 1.0;
            float k = c.z * c.z / dd;
            f += k;
            gr += -2.0 * k * d / dd;
        }
        float cover = clamp((f - 1.0) / max(fwidth(f), 0.0001) + 0.5, 0.0, 1.0);
        cover *= 1.0 - smoothstep(u_geo.w - 0.5, u_geo.w + 1.0, px.y);
        if (cover > 0.0) {
            float e = clamp((f - 1.0) / 1.6, 0.0, 1.0);
            vec2 gn = gr / max(length(gr), 0.0001);
            gn.y = -gn.y;
            vec3 n = normalize(vec3(-gn * (1.0 - e) * 0.95, 0.3 + e * 0.95));
            vec3 lens = bgChroma(p - n.xy * (0.12 + 0.4 * e), lvl, 0.012);
            lens = lens * exp(-SIGMA * (0.08 + 0.6 * e)) + mix(u_deep, u_base, 0.7) * (0.18 + 0.45 * e);
            lens *= 1.0 - 0.4 * sq(1.0 - e);
            float fr = schlick(n.z);
            vec3 seen = lens * (1.0 - fr) + env(reflect(vec3(0.0, 0.0, -1.0), n)) * fr;
            seen += vec3(1.0) * pow(max(dot(n, H0), 0.0), 90.0) * 1.1;
            seen += u_light * pow(1.0 - e, 3.0) * 0.35;
            seen += u_base * pow(max(dot(n, -LD) * 0.5 + 0.5, 0.0), 3.0) * e * 0.55;
            float nf = exp(-sq((px.y - u_geo.w) / (R * 0.09))) * vn(px * 0.25 + T);
            seen = mix(seen, vec3(0.93, 0.97, 1.0), clamp(nf * 0.7, 0.0, 0.8));
            acc = over(vec4(min(seen, 1.0) * cover, cover), acc);
        }
    }

    // armed ring around the blob and completion ring
    if (u_fx.w > 0.5) {
        float rr = abs(length(px - u_blob.xy) - (u_blob.z + 3.5 * dp + u_blob.w * 1.5 * dp));
        float a = (1.0 - smoothstep(0.0, 1.1 * dp, rr)) * (0.55 + 0.35 * u_blob.w);
        acc = over(vec4(vec3(a), a), acc);
    }
    if (u_fx.z < 1.0) {
        float rr = abs(rl * R - (R + 2.0 * dp + 20.0 * dp * u_fx.z));
        float w = (2.0 * (1.0 - u_fx.z) + 0.6) * dp * 0.5;
        float a = (1.0 - smoothstep(0.0, w + 0.6, rr)) * (1.0 - u_fx.z) * 0.9;
        acc = over(vec4(u_light * a, a), acc);
    }
    acc.rgb += (hash(px + T) - 0.5) * 0.012 * acc.a;
    o = acc;
}
