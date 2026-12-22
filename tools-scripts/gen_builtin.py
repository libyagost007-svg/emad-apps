#!/usr/bin/env python3
"""Builds app/src/main/assets/themes/builtin.json from the extracted theme facts (gallery.json, kq1_themes.json).
Not shipped. Usage: python3 -I gen_builtin.py <gallery.json> <kq1_themes.json> <out.json>
Only colour values, names, numbers and flags are reproduced. Image/video references of the studied app are replaced
with our own procedural art ids (gen:*, art:*, scene numbers)."""
import json, sys

g = json.load(open(sys.argv[1], encoding='utf-8'))
kq = json.load(open(sys.argv[2], encoding='utf-8'))
SHAPES = {'qq1.k': 'ROUNDED', 'qq1.l': 'HEXAGON', 'qq1.m': 'CAPSULE', 'qq1.n': 'CHAMFERED', 'qq1.o': 'WAVE', 'qq1.p': 'LEAF',
          'qq1.q': 'ARCH', 'qq1.r': 'SLANTED', 'qq1.s': 'BEVELED', 'qq1.t': 'SHIELD', 'qq1.u': 'CONCAVE', 'qq1.v': 'BLADE',
          'qq1.w': 'MOLDED', 'qq1.x': 'PIXEL', 'qq1.y': 'CAT_STICKER', 'qq1.z': 'PUPPY_COOKIE', 'qq1.A': 'RIBBON', 'qq1.B': 'PLUSH'}
NEW_SECTION = set("pink_plush mint_ribbon puppy_cookies chalk_cats charcoal_pixel silver_cat reflected_indigo reflected_chrome reflected_quartz reflected_copper reflected_emerald reflected_rose_silver reflected_charcoal shape_pearl shape_capsules shape_copper shape_wave shape_jade shape_ceramic shape_prism graphite fire_ice snow crystal_blue crystal_violet crystal_rose crystal_green crystal_teal crystal_gold crystal_red crystal_black crystal_day material_glass material_expressive_glass app_color_glass app_color_expressive_glass".split())
NEW_SET = NEW_SECTION | set("rgb rgb_keys carbon_light carbon_dark rain_city flying_letters ramadan_night rain_glass galaxy gold_pattern pastel_clouds rgb_mechanical time_sky time_nature time_calm dynamic material_light material_dark material_soft_light material_soft_dark material_vivid_light material_vivid_dark chess chess_gold checker_red checker_navy checker_pink checker_mint rows_rainbow rows_sunset rows_ocean rows_forest rows_pastel google google_light google_dark sketch sketch_paper sketch_night soft_relief soft_relief_night soft_relief_dark soft_relief_day material_expressive material_expressive_light material_expressive_dark app_color app_color_light app_color_dark app_color_expressive app_color_expressive_light app_color_expressive_dark".split())
AUTO = {'ios': ('ios_light', 'ios_dark'), 'ios27': ('ios27_day', 'ios27'), 'google': ('google_light', 'google_dark'),
        'soft_relief': ('soft_relief_day', 'soft_relief_dark'), 'classic': ('classic_day', 'classic_night'),
        'sketch': ('sketch_paper', 'sketch_night'), 'blush': ('blush_day', 'blush_night'), 'mech': ('mech_day', 'mech_night')}
BG = {'file:live_themes/pink_plush.jpg': 'gen:felt_pink', 'file:live_themes/mint_plaid.png': 'gen:plaid_mint',
      'file:live_themes/pinterest_bg.webp': 'gen:collage'}
VIDEO_SCENE = {'video:theme_videos/rain_city.mp4': 6, 'video:theme_videos/letters.mp4': 7}
DEFAULTS = {'glass': False, 'glow': '#00000000', 'ios': False, 'iosLayout': False, 'keyDepthDp': 0.0, 'keycap': False,
            'textGlow': '#00000000', 'upperLetters': False, 'outlineColor': '#00000000', 'outlineDp': 1.0,
            'softShadow': '#00000000', 'softHighlight': '#00000000', 'radiusPct': -1, 'sculpted': False,
            'pressTint': '#00000000', 'plainEnter': False, 'gloss': False, 'rgb': 0, 'bgScene': 0, 'pro': False,
            'ledColor': '#00000000', 'glassEdge': '#00000000', 'glassSheen': '#00000000', 'sketch': False,
            'expressive': False, 'remotePremium': False, 'bgImage': None, 'bgDim': 0, 'bgBlur': 0, 'gradientDir': -1,
            'font': None, 'toolbarKey': 0, 'design': None, 'spreadLight': False, 'enterGlow': False,
            'keyAlt': '#00000000', 'textAlt': '#00000000', 'rowKeys': [], 'rowTexts': [], 'nightColors': None,
            'keyPics': {}, 'keyContour': 'ROUNDED', 'reflectedGradient': False, 'symbolHints': False,
            'shiftKey': '#00000000', 'shiftText': '#00000000', 'deleteKey': '#00000000', 'deleteText': '#00000000',
            'modeKey': '#00000000', 'modeText': '#00000000', 'digitKey': '#00000000', 'digitText': '#00000000'}


def clean(t):
    o = {}
    for k, v in t.items():
        if k.startswith('_'):
            continue
        if k == 'keyContour':
            v = SHAPES.get(v, 'ROUNDED')
        if k == 'rgb':
            v = int(v[1:], 16) if isinstance(v, str) else (v or 0)
        if k == 'toolbarKey' and isinstance(v, int) and v != 0:
            v = '#%08X' % (v & 0xFFFFFFFF)
        if k == 'design':
            v = 'carbon' if v else None
        if k == 'bgImage' and v:
            if v in VIDEO_SCENE:
                o['bgScene'] = VIDEO_SCENE[v]
                continue
            v = BG.get(v)
        if k == 'keyPics' and v:
            v = {slot: 'art:' + p.split('/')[-1].split('.')[0] for slot, p in v.items()}
        if k in DEFAULTS and DEFAULTS[k] == v and not (k == 'bgScene' and 'bgScene' in o):
            continue
        if k == 'bgScene' and v == 0 and 'bgScene' in o:
            continue
        o[k] = v
    return o


out = []
for n, t in enumerate(g, 1):
    tid = t['id']
    if n == 121:
        t = dict(t, id='classic_gray')
        tid = 'classic_gray'
    if 'periods' in t:
        e = {'id': tid, 'name': t['name'], 'radiusPct': t.get('radiusPct', 24), 'time': True, 'periods': []}
        for p in t['periods']:
            q = {k: v for k, v in p.items()}
            q['period'] = p['period'].split()[0]
            e['periods'].append(q)
    elif t.get('_note') == 'material/tonal':
        e = {'id': tid, 'name': t['name'], 'palette': True}
    else:
        e = clean(t)
    e['section'] = 'new' if tid in NEW_SECTION else 'basic'
    if tid in NEW_SET:
        e['isNew'] = True
    if tid in AUTO:
        e['autoDay'], e['autoNight'] = AUTO[tid]
    out.append(e)
# hidden light member of ios27 (y0)
day = clean(dict(kq['y0'], id='ios27_day', name='iOS 27'))
day['hidden'] = True
out.append(day)
json.dump(out, open(sys.argv[3], 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
print(len(out), 'themes')
