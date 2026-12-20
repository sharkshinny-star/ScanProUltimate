import json, pathlib, datetime
ROOT = pathlib.Path('mock/project')
INK='#0f172a'; MUT='#475569'; LINE='#cbd5e1'; BLUE='#1d4ed8'; TINT='#dbeafe'; PAPER='#ffffff'; BG='#f1f5f9'; DARK='#111827'; AMB='#b45309'
T='font-size: 11px; line-height: 1.3;'
def d(style, inner=''): return f'<div style="{style}">{inner}</div>'
def mark(inner, extra=''): return d(f'outline: 2px dashed {AMB}; outline-offset: 2px; border-radius: 8px; {extra}', inner)
def chip(t, on=False, dark=False):
    if on: st=f'background: {TINT}; color: {BLUE}; border: 1px solid {BLUE};'
    elif dark: st='background: #1f2937; color: #f8fafc; border: 1px solid #6b7280;'
    else: st=f'background: {PAPER}; color: {INK}; border: 1px solid {LINE};'
    return d(f'{T} {st} padding: 5px 9px; border-radius: 999px; white-space: nowrap; flex: none', t)
def btn(t, kind='fill', grow=False):
    st={'fill':f'background: {BLUE}; color: #fff; border: 1px solid {BLUE};','line':f'background: {PAPER}; color: {BLUE}; border: 1px solid {BLUE};','text':f'background: transparent; color: {BLUE}; border: 1px solid transparent;','red':f'background: {PAPER}; color: #b91c1c; border: 1px solid #b91c1c;'}[kind]
    return d(f'{T} font-weight: 600; {st} padding: 8px 10px; border-radius: 10px; text-align: center; {"flex: 1;" if grow else ""}', t)
def bar(title, lead='←', dark=False):
    c='#f8fafc' if dark else INK
    return d(f'display: flex; gap: 8px; align-items: center; padding: 10px 12px; color: {c}; font-size: 13px; font-weight: 600; flex: none', f'<span>{lead}</span><span>{title}</span>')
def page(w,h,extra=''):  # a sheet of paper with grey lines
    lines=''.join(d(f'height: 3px; background: {LINE}; border-radius: 2px; width: {x}%') for x in (80,95,70,90,60))
    return d(f'width: {w}px; height: {h}px; background: {PAPER}; border: 1px solid {LINE}; border-radius: 4px; box-sizing: border-box; padding: {max(4,w//10)}px; display: flex; flex-direction: column; gap: {max(3,h//14)}px; overflow: hidden; flex: none; {extra}', lines)
def rowitem(thumb, t1, t2, tail=''):
    return d(f'display: flex; gap: 8px; align-items: center; padding: 6px 12px', thumb + d('flex: 1; min-width: 0', d(f'{T} font-weight: 600; color: {INK}', t1) + d(f'{T} color: {MUT}', t2)) + tail)
def glyph(): return d(f'width: 30px; height: 38px; border-radius: 4px; background: #fee2e2; color: #991b1b; font-size: 9px; font-weight: 700; display: flex; align-items: center; justify-content: center; flex: none', 'PDF')
def nav(items): return d(f'display: flex; border-top: 1px solid {LINE}; background: {PAPER}; margin-top: auto; flex: none', ''.join(d(f'{T} flex: 1; text-align: center; padding: 10px 2px; color: {INK}; font-weight: 600', i) for i in items))
def phone(inner, dark=False, label=''):
    return d(f'width: 250px; height: 440px; border: 2px solid #94a3b8; border-radius: 22px; overflow: hidden; background: {DARK if dark else BG}; display: flex; flex-direction: column; position: relative; flex: none; font-family: Inter, system-ui, sans-serif" role="img" aria-label="{label}', inner)
def cam(extra_top='', strip='', bottom=''):
    view = d('flex: 1; position: relative; display: flex; align-items: center; justify-content: center', page(130,180) + strip + extra_top)
    return bar('Document', '✕', True) + view + d('display: flex; align-items: center; justify-content: space-between; padding: 12px 16px; flex: none', bottom)
def shutter(): return d('width: 44px; height: 44px; border-radius: 50%; border: 3px solid #f8fafc; box-sizing: border-box')
def thumb(x=True, w=34,h=44): return d(f'position: relative; width: {w}px; height: {h}px; background: {PAPER}; border-radius: 3px; flex: none', d('position: absolute; top: -6px; right: -6px; width: 16px; height: 16px; border-radius: 50%; background: #f8fafc; border: 1px solid #111827; color: #111827; font-size: 10px; line-height: 14px; text-align: center', '×') if x else '')
done = d(f'{T} background: #34d399; color: #022c22; font-weight: 700; padding: 8px 12px; border-radius: 999px', 'Done · 3')
spacer = d('width: 60px')
strip_over = d('position: absolute; left: 12px; bottom: 6px; display: flex; gap: 10px', thumb()+thumb()+thumb())
items = []
# 1
tip = d('position: absolute; left: 12px; bottom: 62px', mark(d(f'{T} background: #f8fafc; color: {INK}; padding: 8px 10px; border-radius: 8px; display: flex; gap: 10px; align-items: center', f'Tap × to remove a page <b style="color: {BLUE}">Got it</b>')))
items.append(('Camera: first-time tip for the × on a page', phone(cam(strip=strip_over, bottom=spacer+shutter()+done), True, 'Camera now'), phone(cam(extra_top=tip, strip=strip_over, bottom=spacer+shutter()+done), True, 'Camera with tip'),
 'The tip’s tap area would sit on top of the page thumbnails.', 'Small and safe if the tip goes above the strip, as drawn here.'))
# 2
def review(chips, top='', snack=''):
    return bar('Page 1 of 3') + top + d('flex: 1; display: flex; align-items: center; justify-content: center', page(150,200)) + d('display: flex; gap: 6px; padding: 8px 12px; flex-wrap: wrap', chips) + snack + d('padding: 8px 12px 12px', btn('Save'))
items.append(('Review: clearer clean-up chips', phone(review(chip('Remove shadows')+chip('Remove fingers')), False, 'Review now'),
 phone(review(mark(chip('Remove shadows', True), 'border-radius: 999px')+chip('Remove fingers'), top=d(f'height: 3px; background: {BLUE}; width: 55%'), snack=d('padding: 0 12px', mark(d(f'{T} background: {INK}; color: #f8fafc; padding: 8px 10px; border-radius: 8px', 'No fingers found on this page')))), False, 'Review with states'),
 'The chips already have no tick and a spinner exists. The “no fingers found” message needs a change in the image code.', 'Nice to have. The message is the useful part.'))
# 3
stack = mark(d('position: relative; width: 40px; height: 48px', d(f'position: absolute; left: 6px; top: 0; width: 32px; height: 42px; background: #9ca3af; border-radius: 3px') + d(f'position: absolute; left: 0; top: 6px; width: 32px; height: 42px; background: {PAPER}; border-radius: 3px; color: {INK}; font-size: 12px; font-weight: 700; display: flex; align-items: center; justify-content: center', '3')))
items.append(('Camera: page strip off the live picture', phone(cam(strip=strip_over, bottom=spacer+shutter()+done), True, 'Strip over the picture'), phone(cam(bottom=stack+shutter()+done), True, 'Stack in the bottom bar'),
 'Done can save without a review, so the strip is the only place to see and remove pages before saving.', 'Risky: one more tap to see your pages. Decide on the phone.'))
# 4
def sheet(fade):
    chips = d('display: flex; gap: 6px; padding: 4px 12px; overflow: hidden; position: relative', chip('Rename')+chip('Move to folder')+chip('Add reminder')+chip('Copy text') + (d('position: absolute; right: 0; top: 0; bottom: 0; width: 46px; background: linear-gradient(to right, rgba(255,255,255,0), #ffffff)') if fade else ''))
    if fade: chips = mark(chips)
    return d('flex: 1') + d(f'background: {PAPER}; border-radius: 16px 16px 0 0; padding: 12px 0; display: flex; flex-direction: column; gap: 8px', d(f'{T} font-weight: 700; color: {INK}; padding: 0 12px; font-size: 13px', 'Saved') + rowitem(page(40,52), 'Rent agreement 2026', 'PDF · in Work') + chips + d('display: flex; gap: 8px; padding: 4px 12px', btn('Share', grow=True)+btn('Done','line', True)))
items.append(('Saved sheet: fade at the edge of the chip row', phone(sheet(False), False, 'Chips cut at the edge'), phone(sheet(True), False, 'Chips fade out'),
 'Left out of the saved-sheet follow-up as polish.', 'Small and safe. Hints that the row scrolls.'))
# 5
def recent(n, pill):
    th = lambda: d('position: relative; flex: none', page(30,38) + (d('position: absolute; left: 0; right: 0; bottom: 0; background: #16a34a; color: #fff; font-size: 8px; text-align: center; border-radius: 0 0 4px 4px', 'Scan') if pill else ''))
    return ''.join(rowitem(th(), t, 'Yesterday · 2 pages') for t in ['Rent agreement','Electricity bill','Passport','School form','Bank letter','Receipt'][:n])
hero = d(f'margin: 4px 12px; background: {TINT}; border-radius: 14px; padding: 12px; display: flex; flex-direction: column; gap: 8px', d(f'font-size: 14px; font-weight: 700; color: {INK}', 'Scan anything, any time') + btn('Start scanning'))
modes = d('padding: 4px 12px', mark(d('display: flex; gap: 6px', chip('Document')+chip('ID card')+chip('Book')+chip('QR'))))
hn = nav(['Home','Files','Scan','Tools','Settings'])
items.append(('Home: smaller scan card, no “Scan” badge', phone(bar('ScanAnyTime','') + hero + d(f'{T} font-weight: 700; padding: 6px 12px; color: {INK}', 'Recent') + recent(4, True) + hn, False, 'Home now'),
 phone(bar('ScanAnyTime','') + modes + d(f'{T} font-weight: 700; padding: 6px 12px; color: {INK}', 'Recent') + recent(6, False) + hn, False, 'Home with mode chips'),
 'An existing test requires the badge, and you tuned this card yourself.', 'Your call. More recent files fit, but the big card goes.'))
# 6
def doc(now):
    if now:
        mid = d('display: flex; justify-content: center; padding: 6px', page(110,140)) + d(f'{T} color: {MUT}; padding: 2px 12px', 'This page') + d('display: flex; gap: 6px; padding: 2px 12px; overflow: hidden', chip('Crop')+chip('Adjust')+chip('Rotate')+chip('Delete')) + d(f'{T} color: {MUT}; padding: 2px 12px', 'All pages') + d('display: flex; gap: 6px; padding: 2px 12px; overflow: hidden', chip('Watermark')+chip('Page numbers')+chip('Add page')) + d('display: flex; gap: 6px; padding: 6px 12px 0; height: 22px; overflow: hidden', page(30,40)+page(30,40))
        return bar('Rent agreement') + mid + nav(['Share','Page options'])
    mid = d('display: flex; justify-content: center; padding: 8px; position: relative', page(170,226) + d(f'position: absolute; bottom: 14px; {T} background: {INK}; color: #fff; padding: 2px 8px; border-radius: 999px', '1 / 2')) + d('display: flex; gap: 6px; padding: 4px 12px', page(34,44)+page(34,44))
    return bar('Rent agreement') + mid + d('margin-top: auto', mark(nav(['Share','Edit page','More'])))
items.append(('Document page: one bar for all page actions', phone(doc(True), False, 'Document page now'), phone(doc(False), False, 'Document page with one bar'),
 'Crop, Adjust and Rotate move one tap deeper, into “Edit page”.', 'Bigger preview, but Crop is harder to find. Decide on the phone.'))
# 7
def lock(after):
    body = d(f'width: 56px; height: 56px; border-radius: 14px; background: {BLUE}') + d(f'font-size: 14px; font-weight: 700; color: {INK}', 'ScanAnyTime is locked')
    if after: body += mark(d(f'{T} color: #b91c1c; font-weight: 600', 'Not unlocked. Try again'))
    body += d('width: 150px', btn('Unlock'))
    if after: body += mark(btn('Use screen lock','text'))
    return d('flex: 1; display: flex; flex-direction: column; gap: 14px; align-items: center; justify-content: center', body)
items.append(('App lock: say why it failed, offer screen lock', phone(lock(False), False, 'Lock screen now'), phone(lock(True), False, 'Lock screen with message'),
 'It changes the unlock flow, which is security-sensitive and must be written up first.', 'Useful, but only as its own careful task.'))
# 8
def pf(after):
    rows = ''.join(d(f'margin: 4px 12px; border: 2px solid {BLUE if i<2 else LINE}; border-radius: 10px; background: {PAPER}', rowitem(glyph(), n, '…/Download · 1.2 MB')) for i,n in enumerate(['Invoice March.pdf','Ticket.pdf','Offer letter.pdf']))
    acts = ['Share','Merge','To PDF'] + (['Move','Delete'] if after else [])
    b = nav(acts)
    return bar('2 selected','✕') + rows + (d('margin-top: auto', mark(b)) if after else b)
items.append(('Phone files: Move and Delete in the bottom bar', phone(pf(False), False, 'Phone files now'), phone(pf(True), False, 'Phone files with Move and Delete'),
 'These files live outside the app, so a Move or Delete there could not be undone.', 'Leave out unless you accept a confirm box and no Undo.'))
# 9
def fs(after):
    acts = ['Share','Rename','Move to folder','Delete']
    rows = ''
    for a in acts:
        rows += d(f'{T} padding: 9px 14px; color: {"#b91c1c" if a=="Delete" else INK}; font-weight: 600', a)
        if a=='Share' and after: rows += mark(d(f'{T} padding: 9px 14px; color: {INK}; font-weight: 600', 'Share as images'), 'margin: 0 8px')
    return d('flex: 1') + d(f'background: {PAPER}; border-radius: 16px 16px 0 0; padding: 10px 0', rowitem(page(30,38), 'Rent agreement 2026', '3 pages · 20 Dec') + rows)
items.append(('File sheet: “Share as images”', phone(fs(False), False, 'File sheet now'), phone(fs(True), False, 'File sheet with Share as images'),
 'Left out as an extra; sharing as images already exists inside Share.', 'Small and safe. Saves a tap for WhatsApp-style sharing.'))
# 10
def binv(after):
    top = d('display: flex; gap: 8px; padding: 6px 12px', (mark(d('display: flex; gap: 8px', btn('Restore all','line',True)+btn('Empty bin','red',True)), 'flex: 1') if after else btn('Restore all','fill',True)))
    rows = ''.join(rowitem(page(30,38), n, 'Deleted 2 days ago', btn('Restore','text')) for n in ['Old bill','Draft form'])
    return bar('Bin') + top + rows
items.append(('Bin: “Empty bin” beside “Restore all”', phone(binv(False), False, 'Bin now'), phone(binv(True), False, 'Bin with Empty bin'),
 'Left out as an extra. Empty bin deletes for ever, so it needs a confirm box.', 'Handy, with a clear “Delete for ever?” question.'))
# 11
def tile(t, small=False): return d(f'{T} background: {PAPER}; border: 1px solid {LINE}; border-radius: 10px; padding: {"8px 10px" if small else "14px 6px"}; text-align: center; color: {INK}; font-weight: 600; {"flex: none" if small else ""}', t)
names = ['Merge','Compress','Edit PDF','Sign','Split','Protect']
def tools(after):
    grid = lambda xs: d('display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 6px; padding: 4px 12px', ''.join(tile(x) for x in xs))
    h = lambda t: d(f'{T} font-weight: 700; padding: 6px 12px 0; color: {INK}', t)
    if after: return bar('Tools','') + h('Most used') + d('padding: 4px 12px', mark(d('display: flex; gap: 6px; overflow: hidden', ''.join(tile(x, True) for x in names[:5])))) + h('All tools') + grid(names) + grid(['Organise','Watermark','Page numbers'])
    return bar('Tools','') + h('Most used') + grid(names) + h('All tools') + grid(names)
items.append(('Tools tab: “Most used” as one small row', phone(tools(False), False, 'Tools now'), phone(tools(True), False, 'Tools with a most-used row'),
 'Most used is a deliberate feature with its own tests (pins, order, Reset).', 'Shorter page, but it changes something you asked for. Your call.'))
# 12
def pick(after):
    rows = ''.join(rowitem(mark(page(30,38)) if (after and i==0) else (page(30,38) if after else glyph()), n, ('3 pages · ' if after else '') + '1.2 MB') for i,n in enumerate(['Rent agreement','Electricity bill','Passport','School form','Bank letter']))
    return d('flex: 0 0 40px') + d(f'background: {PAPER}; border-radius: 16px 16px 0 0; padding: 12px 0; flex: 1', d(f'font-size: 13px; font-weight: 700; color: {INK}; padding: 0 12px 6px', 'Choose a PDF to compress') + rows)
items.append(('File picker: first-page pictures', phone(pick(False), False, 'Picker now'), phone(pick(True), False, 'Picker with page pictures'),
 'Loading a picture for every file can slow the picker on long lists.', 'Helps you find the file. Needs a speed check on the phone.'))
# 13
def res(after):
    area = d(f'margin: 8px 12px; height: 170px; border-radius: 12px; background: {"#e2e8f0"}; display: flex; align-items: center; justify-content: center', mark(page(100,140)) if after else glyph())
    if after: lines = d(f'{T} color: {INK}; padding: 2px 12px', f'Saved in Files › Made with tools · <b style="color: {BLUE}">Change</b>'); btns = d('display: flex; gap: 6px; padding: 8px 12px', btn('Open','fill',True)+btn('Share','line',True)+btn('To device','line',True))
    else: lines = d(f'{T} color: {INK}; padding: 2px 12px', 'Saved in Files › Made with tools') + d(f'{T} color: {MUT}; padding: 2px 12px', 'Saved in ScanAnyTime · Save to device for other apps'); btns = d('display: flex; gap: 6px; padding: 8px 12px', btn('Open','fill',True)+btn('Share','line',True))
    return bar('Compressed','✕') + area + d(f'font-size: 13px; font-weight: 700; color: {INK}; padding: 2px 12px', 'Rent agreement (small).pdf') + lines + btns
items.append(('Result card: show page 1, one “Saved in” line', phone(res(False), False, 'Result card now'), phone(res(True), False, 'Result card with preview'),
 'The blank preview may only be the test setup; on a phone it may already show the page.', 'Check on the phone first. If it is blank there, build it.'))
# 14
def xb(after):
    if not after: return bar('Compress PDF','✕') + d('flex: 1; display: flex; align-items: center; justify-content: center', page(140,190)) + d(f'{T} color: {MUT}; padding: 0 12px 4px', 'Other screens use ←') + d('padding: 0 12px 12px', btn('Compress PDF'))
    return mark(bar('Compress PDF','✕'), 'margin: 4px') + d('flex: 1; display: flex; align-items: center; justify-content: center', page(120,150)) + mark(d(f'background: {PAPER}; border-radius: 16px 16px 0 0; padding: 12px; display: flex; flex-direction: column; gap: 8px', d(f'font-size: 13px; font-weight: 700; color: {INK}', 'Discard changes?') + d('display: flex; gap: 8px', btn('Keep editing','line',True)+btn('Discard','red',True))), 'margin: 0 4px')
items.append(('Tool pages: one rule for ✕ and ←', phone(xb(False), False, 'Tool page now'), phone(xb(True), False, 'Tool page asking before discarding'),
 'The shared tool page cannot tell whether you have unsaved edits, so it cannot pick ← or ✕.', 'Good rule. Needs each tool to report its edits first.'))
# 15
def org():
    def t(n, on): return d(f'position: relative; border: {"3px solid "+BLUE if on else "1px solid "+LINE}; border-radius: 8px; background: {PAPER}; padding: 6px; display: flex; flex-direction: column; align-items: center; gap: 4px', (d(f'position: absolute; top: -8px; right: -8px; min-width: 18px; height: 18px; border-radius: 999px; background: {BLUE}; color: #fff; font-size: 10px; font-weight: 700; display: flex; align-items: center; justify-content: center', str(n)) if on else '') + page(56,72) + d(f'{T} color: {INK}; font-weight: 600', f'Page {n}'))
    return bar('Organise pages') + d('display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; padding: 12px', t(1,True)+t(2,True)+t(3,False)+t(4,False)+t(5,False)+t(6,False)) + d('margin-top: auto; padding: 12px', btn('Save 6 pages'))
items.append(('Organise: share the selection code with Files', phone(org(), False, 'Organise now'), phone(org(), False, 'Organise after, unchanged'),
 'A test checks the exact size of Organise’s own numbered pill.', 'Nothing you would see. Code tidy-up only.'))

HEAD = '''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>%s</title>
<script src="./support.js"></script>
</head>
<body>
<x-dc>
<helmet>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter:wght@400;600;700&display=swap">
<style>
body{margin:0}
</style>
</helmet>
%s
</x-dc>
<script type="text/x-dc" data-dc-script data-props='{"$preview":{"width":760,"height":700}}'>
class Component extends DCLogic {
renderVals() {
return {};
}
}
</script>
</body>
</html>
'''
W,H = 760,700
boards = {}; order = []
for i,(title, now, after, why, view) in enumerate(items):
    n = i+1
    cap = lambda t: f'<div style="font-size: 13px; font-weight: 700; color: {MUT}; text-transform: uppercase; letter-spacing: 0.06em">{t}</div>'
    col = lambda t, ph: f'<div style="display: flex; flex-direction: column; gap: 8px; align-items: center">{cap(t)}{ph}</div>'
    body = (f'<div style="width: {W}px; height: {H}px; box-sizing: border-box; padding: 28px 32px; background: #ffffff; font-family: Inter, system-ui, sans-serif; display: flex; flex-direction: column; gap: 16px">'
      f'<div style="display: flex; gap: 12px; align-items: baseline"><div style="font-size: 15px; font-weight: 700; color: {BLUE}">{n} of 15</div><h1 style="margin: 0; font-size: 22px; line-height: 1.2; color: {INK}">{title}</h1></div>'
      f'<div style="display: flex; gap: 40px; justify-content: center">{col("Now", now)}{col("If built", after)}</div>'
      f'<div style="display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 24px">'
      f'<div><div style="font-size: 12px; font-weight: 700; color: {MUT}">Why it was skipped</div><p style="margin: 4px 0 0; font-size: 14px; line-height: 1.4; color: {INK}">{why}</p></div>'
      f'<div><div style="font-size: 12px; font-weight: 700; color: {MUT}">My view</div><p style="margin: 4px 0 0; font-size: 14px; line-height: 1.4; color: {INK}">{view}</p></div>'
      f'</div></div>')
    name = 'Main.dc.html' if n==1 else f'Item{n:02d}.dc.html'
    (ROOT/name).write_text(HEAD % (f'{n}. {title}', body))
    boards[name] = {'x': (i%5)*(W+80), 'y': (i//5)*(H+120), 'w': W, 'h': H, 'title': f'{n}. {title}'}
    order.append(name)
canvas = {'v':3,'createdOnFiles':{'v':1,'at':datetime.datetime.utcnow().strftime('%Y-%m-%dT%H:%M:%SZ')},'title':'Skipped UI items: 15 mock-ups','launch':{'view':'canvas'},'pages':[],'boards':boards,'order':order,
 'notes':{'head':{'x':0,'y':-300,'text':'Skipped UI items: now and if built (sketches, dashed line = the change)','kind':'title1','maxW':5*W+4*80}},'designSystems':[]}
(ROOT/'canvas.json').write_text(json.dumps(canvas))
print(len(items), sum(len((ROOT/n).read_text()) for n in order))
