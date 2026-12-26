-- «Атлас рыбака». Native pixel grids for the Minecraft Java dialog.
-- Run with Aseprite in batch mode. All drawing is on editable RGB layers.
local root = app.params["atlas"] or "./"
local sprite, canvas, layer, ox, oy
local function start(w,h)
  sprite=Sprite(w,h,ColorMode.RGB)
  sprite.layers[1].name="Сетка"
  layer=nil; canvas=nil; ox=0; oy=0
end
local function flush()
  if canvas then sprite:newCel(layer,1,canvas,Point(0,0)) end
end
local function plane(name)
  flush()
  layer=sprite:newLayer(); layer.name=name
  canvas=Image(sprite.width,sprite.height,ColorMode.RGB)
  ox,oy=0,0
end
local function finish(name)
  if (app.params["index-only"] and name~="atlas_table" and name~="atlas_index")
    or (app.params["icons-only"] and name~="atlas_icons") then
    sprite:close()
    return
  end
  flush()
  sprite:deleteLayer(sprite.layers[1])
  sprite:saveAs(root.."art/"..name..".aseprite")
  sprite:saveCopyAs(root.."resourcepack/assets/arc/textures/font/fishing/"..name..".png")
  print(name.." "..sprite.width.."×"..sprite.height.." layers="..#sprite.layers)
  sprite:close()
end
local function rgb(c)
  return app.pixelColor.rgba((c>>16)&255,(c>>8)&255,c&255,255)
end
local function p(x,y,c)
  x=math.floor(x)+ox; y=math.floor(y)+oy
  if x>=0 and y>=0 and x<canvas.width and y<canvas.height then canvas:drawPixel(x,y,rgb(c)) end
end
local function r(x,y,w,h,c)
  for yy=y,y+h-1 do for xx=x,x+w-1 do p(xx,yy,c) end end
end
local function line(x,y,u,v,c)
  local n=math.max(math.abs(u-x),math.abs(v-y),1)
  for i=0,n do p(x+(u-x)*i/n+.5,y+(v-y)*i/n+.5,c) end
end
local function poly(points,c)
  for i=1,#points-2,2 do line(points[i],points[i+1],points[i+2],points[i+3],c) end
end
local function plate(x,y,w,h,cut,c)
  r(x+cut,y,w-2*cut,h,c)
  for i=1,cut do r(x+cut-i,y+i,w-2*cut+2*i,h-i*2,c) end
end
local ink,brown,walnut,cedar,honey,gold,cream=0x100f1c,0x331e24,0x633123,0x994d2d,0xc9793c,0xf2b65a,0xffe19a
local sea,blue,teal,mint=0x0d1e2b,0x17384c,0x236071,0x75dfc8
local function bolt(x,y)
  r(x-1,y-1,3,3,0x311e20); r(x-1,y-1,2,2,0xb36a34); p(x-1,y-1,cream); p(x,y-1,gold)
end
local function brass(x,y,w,h)
  r(x,y,w,h,0x542a22); r(x+1,y,w-2,h-1,0x9d542e)
  r(x+1,y+1,w-2,2,gold); r(x+1,y+h-4,w-2,2,honey)
  r(x+1,y+1,1,h-3,cream); r(x+w-2,y+2,1,h-4,0xc48038)
end
local function timber(x,y,w,h)
  r(x,y,w,h,brown); r(x+1,y+1,w-2,h-3,0x733c2a); r(x+2,y+1,w-4,2,honey)
  for j=3,h-4 do
    local t=(j*31+17)%11
    for i=t,w-7,17 do
      local len=math.min(w-i-1,3+(j*13+i*7)%11)
      r(x+i,y+j,len,1,((i+j)%3==0) and 0x5d3026 or 0x85442b)
    end
  end
  r(x+2,y+h-3,w-4,1,0x4c2624)
end
local function star(x,y,c)
  r(x-1,y,3,1,c); r(x,y-1,1,3,c); p(x,y,0xfff5c2)
end
local function bobber(x,y)
  r(x,y-5,1,7,ink); r(x-1,y-3,3,6,ink); r(x-2,y-2,5,4,ink)
  r(x-1,y-2,3,2,0xf04c35); p(x-1,y-2,0xffce73); r(x-1,y,3,1,0xfff6d5); p(x,y+1,0xc6f8e6)
  r(x-5,y+2,4,1,0x52cfcd); r(x+2,y+2,5,1,0x52cfcd); r(x-3,y+3,7,1,mint)
end
local function lettering(t,x,y,c)
  -- Compact hand-lettered Cyrillic, 5×7. Only the fixed table headers are painted.
  local letters={
    ['Р']={30,17,17,30,16,16,16}, ['Ы']={17,17,17,29,21,21,29}, ['Б']={31,16,16,30,17,17,30},
    ['А']={14,17,17,31,17,17,17}, ['К']={17,18,20,24,20,18,17}, ['Л']={7,9,9,9,9,9,17},
    ['Ё']={10,0,31,16,30,16,31}, ['В']={30,17,17,30,17,17,30}, ['Г']={31,16,16,16,16,16,16},
    ['Д']={6,10,10,10,10,31,17}, ['Е']={31,16,16,30,16,16,31}, ['И']={17,17,19,21,25,17,17},
    ['С']={14,17,16,16,16,17,14}, ['Т']={31,4,4,4,4,4,4}, ['Ь']={16,16,16,30,17,17,30},
    ['О']={14,17,17,17,17,17,14}, ['Ц']={18,18,18,18,18,31,1}, ['М']={17,27,21,21,17,17,17},
    ['Н']={17,17,17,31,17,17,17}, ['Я']={15,17,17,15,5,9,17},['Ч']={17,17,17,15,1,1,1},
    ['Щ']={21,21,21,21,21,31,1}, ['П']={31,17,17,17,17,17,17}, ['У']={17,17,10,4,4,8,16},
  }
  for _,code in utf8.codes(t) do
    local a=letters[utf8.char(code)]
    if not a then x=x+4 else
      for j=0,6 do for i=0,4 do if ((a[j+1]>>(4-i))&1)~=0 then p(x+i,y+j,c) end end end
      x=x+6
    end
  end
end

-- Header. A timber sign bound with brass hoops, a fishing line and a compass rose.
start(254,29)
plane("Силуэт и доски")
plate(0,2,254,26,4,ink); plate(1,3,252,23,3,walnut)
timber(3,3,248,22); r(6,4,242,1,0xe9a052)
r(2,14,249,1,0x502721); r(7,15,241,1,0xa65830)
for _,x in ipairs({10,237}) do brass(x,1,7,25); bolt(x+4,7); bolt(x+4,20) end
plane("Накладка и золотая насечка")
plate(43,2,167,24,4,0x3d2020); plate(44,3,165,21,3,0xd78d43)
plate(45,4,163,19,3,0x4a2d26); plate(46,5,161,17,3,0x172b32); plate(47,6,159,15,3,0x193942)
r(52,5,148,1,0x71412e); r(55,21,146,1,0x0c1a21)
for _,x in ipairs({56,197}) do star(x,13,gold); p(x-4,13,honey); p(x+4,13,honey) end
r(67,9,12,1,0x306068); r(70,18,13,1,0x112933); r(170,9,14,1,0x306068); r(173,18,12,1,0x112933)
plane("Леска, поплавок и компас")
poly({19,11,24,6,32,5,35,8,35,14},0x421d20); poly({19,10,24,5,32,4,35,7,35,13},cream)
r(20,19,20,1,0x462526); r(22,20,13,1,0x331c23)
bobber(35,16)
poly({23,8,21,15,22,18,24,19,26,19,28,17,28,14},ink)
poly({23,8,22,15,23,17,24,18,26,18,27,17,27,14},0xc5e2ca); p(26,15,cream)
plate(214,4,19,19,5,brown); plate(215,5,17,17,4,gold); plate(216,6,15,15,4,0x75402d)
plate(217,7,13,13,3,0x152a32); r(223,8,1,11,0x49888e); r(218,13,11,1,0x49888e)
for i=0,4 do r(221+i,14-i,3,1,i<2 and 0x9fd6c8 or 0xfb6a43) end
p(223,13,cream); p(227,9,cream)
finish("atlas_sign")

-- Panoramic lake with sunrise, boat, distant trees and the engraved column ruler.
start(288,36)
plane("Берег и рассвет")
r(0,0,288,36,ink); r(1,1,286,33,0x80503b)
r(2,1,284,1,gold); r(2,2,284,19,sea)
for j,c in ipairs({0x955279,0xb35e79,0xd26c74,0xe77a63,0xf28d5d,0xffa65e,0xffb965,0xffc971,0xffdb81,0xffdc89}) do r(93,j+1,101,1,c) end
r(118,5,11,1,0xffaa78); r(122,4,11,1,0xffaa78); r(152,6,13,1,0xffbc75);r(155,5,8,1,0xffbc75)
plate(137,4,11,11,3,0xffdc79); plate(138,5,9,9,2,0xfff1a3)
for i=95,192 do
  local h=math.floor(3+math.sin(i*.22)*1.5+math.sin(i*.6)*.8)
  if i<134 or i>150 then r(i,12-h,1,h,0x8c4c64) end
end
r(93,12,101,10,0x224357); r(97,12,95,2,0x66556a); r(117,13,51,1,0xc37a65)
r(125,12,38,1,0xf09969); r(134,12,15,2,0xffcf6d)
for i=0,8 do
  local w=14-i
  r(142-math.floor(w/2)+(i*7%5)-2,12+i,w,1,({0xffda73,0xffcd6c,0xe49967,0xd27560,0xb76362,0x864c5e,0x7f4e62,0x614f63,0x664456})[i+1])
  r(110+(19*i)%51,13+i,3+i%3,1,0x408893)
end
plane("Лодка и лес")
local function pine(x,y,h,c)
  r(x,y-h,1,h,c)
  for j=1,h-2 do
    local a=math.floor((j+(j%3))/3)
    r(x-a,y-h+j,2*a+1,1,c)
  end
end
for _,t in ipairs({{100,10},{105,9},{110,11},{115,8},{119,5},{123,6},{127,4},{161,4},{165,6},{170,9},{175,6},{180,10},{185,8},{190,11}}) do pine(t[1],13,t[2],0x31304a) end
for i=92,123 do local h=math.floor((125-i)*.23);r(i,15-h,1,h,0x122837)end
for i=164,193 do local h=math.floor((i-162)*.25);r(i,15-h,1,h,0x122837)end
for _,t in ipairs({{106,10},{112,7},{116,11},{122,5},{169,6},{174,9},{179,7},{182,11}}) do pine(t[1],15,t[2],0x122837) end
r(148,15,16,1,0x271f2c);r(149,16,14,1,0x39212c);r(151,17,10,1,0x211d2b)
r(150,15,12,1,0xaf5837);r(151,15,5,1,gold); p(148,14,ink);p(164,14,ink)
r(154,12,3,3,0x281e2d); r(154,10,2,2,ink); r(153,10,5,1,ink);p(155,9,ink)
poly({155,13,152,13,149,10,146,9,142,10,140,12},0x321f2a)
r(151,19,13,1,0x162834);r(152,20,6,1,0x426575); p(140,14,0xff4b2f)
for _,t in ipairs({{119,5},{132,7},{163,3}}) do p(t[1],t[2],0x492f42);p(t[1]+1,t[2]+1,0x492f42);p(t[1]+2,t[2],0x492f42) end
plane("Кожа и латунь")
for _,q in ipairs({{2,104},{183,103}}) do
  local x,w=q[1],q[2]
  plate(x,2,w,20,3,0x103044);r(x+1,2,w-2,1,0x336570)
  r(x+3,19,w-6,1,0x0e2131)
  for _,endx in ipairs({x+1,x+w-3}) do r(endx,5,2,11,0x214452) end
end
r(8,13,86,6,0x071720);r(8,19,86,1,0x477277)
for j=0,16 do r(9+5*j,14,4,4,0x294654);r(9+5*j,14,4,1,0x132732) end
r(0,21,288,15,0x201620);r(1,21,286,13,0x432729)
r(2,22,284,11,0x693522);r(3,23,282,9,0x7c4429)
r(3,22,282,1,0xb26a35);r(4,33,280,1,0xe59a50)
for _,x in ipairs({1,34,123,187,251,284}) do r(x,23,1,9,0x442329);r(x+1,23,1,9,0xaf6435) end
for _,x in ipairs({7,14,21,28}) do r(x,24,1,3,0xf3bd68);r(x+3,24,1,2,0xbd7e47) end
r(6,30,20,1,0xbf7642);r(11,28,18,1,0xe19a50)
for _,t in ipairs({{"РЫБА",40},{"ГДЕ ИСКАТЬ",128},{"РЕКОРД",197},{"ЦЕЛЬ",258}}) do
  lettering(t[1],t[2],25,0x462126); lettering(t[1],t[2],24,0xffdc8e)
end
finish("atlas_bay")

-- The navigation and bookmark widgets share a sheet. Unused right pixels stay transparent.
local colors={
  wood={0x25171f,0xcd8644,0x99512e,0x75402b,0x593024,0x472325,0xf7c273},
  aqua={0x071923,0x65bca5,0x26686a,0x1d5158,0x153941,0x102931,0xa3ead2},
  blue={0x0a1426,0x5c94b0,0x29536f,0x213f5b,0x182d46,0x112338,0x93d4e4},
  rose={0x1c1524,0xc97a65,0x8e4243,0x73353c,0x542636,0x39212d,0xffbd80},
  amber={0x1d151c,0xffd26c,0xc67933,0x905032,0x663124,0x492420,0xffea9d}
}
local function button(w,theme,plain)
  local t=colors[theme]
  r(0,0,w,18,t[1]);r(1,0,w-2,17,t[2]);r(1,1,w-2,15,t[3]);r(1,5,w-2,11,t[4]);r(1,13,w-2,3,t[5]);r(1,16,w-2,1,t[6])
  r(0,2,1,13,t[2]);r(w-1,2,1,13,t[6])
  for x=4,w-7,11 do r(x,1,math.min(4,w-x-1),1,t[2]);r(x+2,14,3,1,t[4]) end
  r(1,1,2,1,t[7]);r(w-4,1,2,1,t[7])
  if w>100 and not plain then
    for _,x in ipairs({4,w-5}) do bolt(x,9); r(x-1,3,2,1,t[4]);r(x,13,2,1,t[3]) end
    r(28,3,1,12,t[5]);r(29,3,1,12,t[2])
    r(w-28,3,1,12,t[5]);r(w-27,3,1,12,t[2])
    for i=0,3 do p(w-17+i,5+i,t[7]);p(w-17+i,11-i,t[7]);p(w-16+i,6+i,t[6]);p(w-16+i,12-i,t[6])end
  end
end
local function arrow(x,y,d)
  for i=0,4 do
    r(x+d*i,y-i,1,2*i+1,0x4b2723)
    r(x+d*i,y-i-1,1,2*i+1,gold);p(x+d*i,y-i-1,cream)
  end
  line(x+d*5,y-2,x+d*9,y-2,cream);line(x+d*5,y-1,x+d*9,y-1,gold);line(x+d*5,y,x+d*9,y,0xc68643)
end
local function book(x,y)
  for i=0,1 do
    local u=x+7*i
    r(u,y+1,8,11,ink);r(u+1,y+1,6,9,0xaf6b3b);r(u+1,y,6,9,0xe8c072)
    r(u+2,y+1,5,7,0xffe4a0);r(u+1,y+10,6,1,0x965036)
    for j=0,2 do r(u+2,y+2+j*2,4-j%2,1,0xb17549)end
  end
  r(x+7,y+1,1,10,0x945636);r(x+10,y-1,2,5,0xce4346);p(x+10,y-1,0xff9870)
end
local function marker(x,y,chosen)
  local c=chosen and 0xffca51 or 0x74a7b2
  local m=chosen and 0xe87533 or 0x325671
  for i=0,4 do
    local h=13-math.min(i,3)
    for _,dx in ipairs({i,8-i})do
      r(x+dx,y,1,h,ink);r(x+dx,y+1,1,h-2,c);r(x+dx,y+2,1,h-4,m)
    end
  end
  r(x-1,y,11,1,ink);r(x,y+1,9,1,chosen and 0xfff0a2 or 0xa2d7d4)
  if chosen then star(x+4,y+5,0xffdf6c) else r(x+3,y+4,3,1,c);r(x+4,y+3,1,3,c) end
end
start(248,18*15)
plane("Объём и узор")
for i,t in ipairs({{34,"blue"},{34,"amber"},{34,"wood"},{34,"wood"},{248,"aqua"},{248,"blue"},{248,"amber"},{248,"wood"},{248,"rose"},{90,"rose"},{90,"wood"},{34,"aqua"},{34,"blue"},{34,"aqua"},{248,"blue"}}) do
  oy=(i-1)*18;button(t[1],t[2])
end
plane("Закладки, страницы и книга")
marker(12,2,false);oy=18;marker(12,2,true)
oy=36;arrow(5,9,1);oy=54;arrow(28,9,-1)
oy=90;book(10,4)
oy=162;r(9,4,10,10,brown);r(10,5,8,8,0x9a4539)
for i=0,5 do p(11+i,6+i,cream);p(16-i,6+i,cream)end
oy=180;arrow(9,9,1)
oy=198;bobber(16,10)
oy=216;poly({11,4,14,9,17,11,20,10,22,4},mint);r(10,3,3,2,cream);r(21,3,3,2,cream);star(16,12,gold)
oy=234;arrow(22,9,-1);r(9,6,5,1,mint);r(7,9,5,1,cream);r(10,12,4,1,mint)
finish("atlas_controls")

-- Individual pictograms. An intentional glint at the right fixes every advance at 19.
local function icon(i)
  oy=i*18
  p(17,4,0x6daaa7)
  if i==0 then
    r(9,2,2,8,ink);poly({9,2,9,11,7,13,5,13,3,11,3,8},0x89b0be)
    poly({10,2,10,11,8,14,6,14,4,12,4,9},0xd8fff1)
    r(8,2,4,1,cream);p(5,10,cream);p(6,11,teal)
  elseif i==1 then
    local path={3,12,4,9,6,8,8,9,10,11,12,11,13,8,12,6,9,5,8,3}
    for _,a in ipairs({{2,0x291e32},{1,0xa83d53},{0,0xff847e}}) do
      for u=-a[1],a[1] do for v=-a[1],a[1] do
        if u*u+v*v<=a[1]*a[1]+1 then
          local coords={};for j=1,#path,2 do coords[j]=path[j]+u;coords[j+1]=path[j+1]+v end
          poly(coords,a[2])
        end
      end end
    end
    r(4,8,3,1,0xffc291);r(9,4,2,1,0xffc291);p(12,8,0xffc291);p(9,10,0x842d49);p(6,9,0xbb4559)
  elseif i==2 then
    plate(2,6,13,9,3,0x3e272e);plate(3,6,11,8,2,0xb26a39);plate(3,5,10,7,2,0xe7a652)
    plate(5,3,8,7,2,0xf5c777);plate(6,4,5,3,1,0xffefb5);r(4,10,3,1,0xffd781);p(11,9,0xca8342)
  elseif i==3 then
    plate(2,3,13,11,3,0x441f2c);plate(3,4,11,9,3,0xbd4751);plate(3,4,9,7,2,0xff825e)
    r(4,5,5,2,0xffc58a);r(3,9,6,5,0x17384c);r(4,8,5,1,0xa23d47);r(7,11,3,3,0xf77865)
    r(6,12,2,3,0xfbb079);r(11,6,1,4,0x982e45);p(12,6,ink);p(12,5,cream)
    poly({13,4,15,3,14,2,11,2},0xffb287);poly({13,5,16,6,16,8},0xf6a37a)
  elseif i==4 then
    for _,t in ipairs({{2,4},{10,3}}) do plate(t[1],t[2],5,7,1,0x28657b);plate(t[1]+1,t[2]+1,3,5,1,0x82e0d1) end
    plate(5,7,7,9,2,0x355d38);plate(6,8,5,6,1,0xc1db41);plate(7,9,3,4,1,0xffff8c)
    r(7,5,3,4,0x182033);p(7,6,cream);p(9,6,cream);star(13,12,0xffde65);star(3,3,0xe2ed8b)
  elseif i==5 then marker(4,2,true)
  elseif i==6 then book(1,4)
  elseif i==7 then bobber(8,10)
  elseif i==8 then
    for _,t in ipairs({{2,8},{6,5},{10,8}}) do r(t[1],t[2],4,6,0x9d5832);r(t[1]+1,t[2],3,4,gold) end
    r(2,13,13,2,cream);star(8,3,cream)
  elseif i==9 then
    -- Hand-drawn beer mug, rows 1–16. The shared glint above sets the advance.
    local colors={I=ink,W=0xfffbe8,F=0xb5ddd8,S=0x6daaa7,H=0xffe48b,A=0xffb62e,T=0xd56b20,D=0x873621}
    for y,row in ipairs({
      "......III",
      "...IIIWWWIII",
      "..IWWFWWWFWWI",
      ".IWWWWWWWWFWFI",
      ".IWWWWWWWWFFFI",
      ".IFWWFFWWFFFIIII",
      "..IFWFTTDTTDIWFFI",
      "..ISWTAHTATDIIIFI",
      "..ISWHAHAATDI..FI",
      "..IWFHAHAATDI..SI",
      "..IWTHAAAATDI..SI",
      "..IWTAAATTTDIIISI",
      "..IFTTTTDDDDSSSI",
      "..IFWWWFFFFFIII",
      "...IFFFSSSSI",
      "....IIIIIII",
    }) do
      for x=1,#row do
        local color=colors[row:sub(x,x)]
        if color then p(x-1,y,color) end
      end
    end
  end
end
start(18,18*10)
plane("Снасти и заметки")
for i=0,8 do icon(i) end
plane("Пиво")
icon(9)
finish("atlas_icons")
if app.params["icons-only"] then return end
start(4,4)
plane("Звено шкалы");r(0,0,4,4,0x299e94);r(0,0,4,3,0x55dfaf);r(0,0,4,1,0xc1ffd7);r(3,1,1,2,0x389789)
finish("atlas_meter")

-- Pages share the normal Java text grid. Margins, clips and line heights are all
-- logical GUI pixels. The three painted sections leave the live text unbaked.
start(248,144*6)
plane("Обложка")
local function page(y,n)
  oy=y;local h=8+9*n
  plate(0,0,248,h,3,ink);plate(1,1,246,h-2,2,0xa15c36)
  plate(2,2,244,h-4,2,0x57312b);r(3,3,242,h-6,0x142d40)
  r(4,3,240,1,0x22526a);r(4,h-4,240,1,0x0b1b2b)
  for _,x in ipairs({1,245}) do
    r(x,5,2,h-10,0x7d422a)
    for yy=6,h-6,5 do r(x,yy,1,2,0xc17c3c) end
  end
  for _,x in ipairs({3,244})do bolt(x,3);bolt(x,h-4)end
end
page(0,2);page(144,4);page(288,10);page(432,15)
plane("Переплёт и закладки")
for i=0,1 do
  oy=i*144
  for _,x in ipairs({7,236})do
    r(x,7,5,1,0x3c7883);r(x+1,8,3,1,0x35848a);p(x+2,9,mint)
    r(x,15,5,1,0x3c7883);r(x+1,14,3,1,0x35848a);p(x+2,13,mint)
  end
end
oy=288
plate(5,3,53,35,3,0x0a1828);plate(6,4,51,33,3,0x1d5266)
for i=0,14 do
  local c=({0x3a8891,0x29707d,0x266375,0x25566b,0x1c445f})[1+math.floor(i/3)]
  r(7,5+2*i,49,2,c)
  r(8+(i*19)%39,6+2*i,3+i%6,1,i<6 and 0x4c909a or 0x326479)
end
r(9,5,8,1,0xaee7cc);r(38,7,12,1,0x69a69e)
r(4,40,240,9,0x1e4956);r(4,67,240,9,0x1e4956)
for _,x in ipairs({9,235}) do star(x,53,0xbd8848);star(x,71,0xe8a04d) end
r(19,71,55,1,0x36707b);r(174,71,55,1,0x36707b)
oy=432
for _,base in ipairs({39,66,93,120}) do
  r(4,base+1,240,9,0x1d4a56)
  for _,x in ipairs({16,231}) do star(x,base+5,0xd3984b) end
  r(23,base+5,35,1,0x347179);r(189,base+5,35,1,0x347179)
end
plane("Состояния справочника")
oy=576
-- These two small inlays substitute the atlas-only column and the offline meter.
r(0,23,31,9,0x7c4429);lettering("ИГРА",3,25,0x462126);lettering("ИГРА",3,24,0xffdc8e)
oy=720;r(0,12,86,8,0x103044)
finish("atlas_paper")

-- Two equal native columns at 143 px each. Retain the previous sheets for
-- servers that still use the old 250 + 36 layout during a rolling update.
local function composite(name)
  local source=app.open(root.."art/"..name..".aseprite")
  local image=Image(source.spec)
  image:drawSprite(source,1)
  source:close()
  return image
end
start(288,36)
plane("Рассвет и шкала")
canvas:drawImage(composite("atlas_bay"))
plane("Колонки атласа")
r(36,23,248,9,0x7c4429)
for _,x in ipairs({143,194,251}) do
  r(x,23,1,9,0x442329);r(x+1,23,1,9,0xaf6435)
end
for _,t in ipairs({{"РЫБА",40},{"МЕСТО",155},{"РЕКОРД",206},{"ЦЕЛЬ",258}}) do
  lettering(t[1],t[2],25,0x462126);lettering(t[1],t[2],24,0xffdc8e)
end
finish("atlas_table")

-- Each 248×18 font cell has an independent advance. The two halves of the
-- catalogue finish on x=140, and journal strips span all 248 pixels.
start(248,18*12)
plane("Портреты и рекорды")
local rows=composite("rows")
for i=0,1 do
  canvas:drawImage(Image(rows,Rectangle(0,i*18,140,18)),Point(0,i*18))
  canvas:drawImage(Image(rows,Rectangle(247,i*18,1,18)),Point(140,i*18))
end
canvas:drawImage(Image(rows,Rectangle(140,0,108,18)),Point(0,36))
oy=36
r(0,1,1,16,0x244557)
r(107,0,34,18,0x0d2032)
plane("Наживка, помощь и главы")
for i,t in ipairs({"aqua","blue","wood"}) do oy=(i+4)*18;button(141,t) end
plane("Перелистывание")
for i=0,1 do
  oy=(3+i)*18;button(141,"wood",true)
  local function at(x) return i==0 and x or 140-x end
  -- Point outwards, with a bright upper bevel and a dark lip under the shaft.
  for q=0,5 do
    local x=at(10+q)
    r(x,9-q,1,2*q+1,0x442128)
    r(x,8-q,1,2*q+1,gold);p(x,8-q,cream)
  end
  for x=16,26 do
    r(at(x),7,1,5,0x462126);r(at(x),7,1,4,0xc77936)
    r(at(x),7,1,3,gold);p(at(x),7,cream)
  end
  r(at(33),3,1,12,0x55292a);r(at(34),3,1,12,0xbf7840)
  bolt(at(132),9)
end
-- The first/last strips add the book cover. All others advance by exactly
-- one native line (9 px), keeping the rule in the same glyph row as its caption.
plane("Переплёт")
for i=0,3 do
  oy=(8+i)*18
  -- Font baseline 7 + body padding 4 - ascent 13. Retain the top edge inside the scissor.
  local top=i==0 and 2 or 5
  local bottom=i==3 and 17 or 13
  r(0,top,248,bottom-top+1,ink);r(1,top,246,bottom-top+1,0x7d422a)
  r(3,top,242,bottom-top+1,0x142d40)
  for _,x in ipairs({1,245}) do r(x,7,1,2,0xc17c3c);r(x,12,1,2,0xc17c3c) end
  if i==0 or i==3 then
    local edge=i==0 and top or bottom
    local dir=i==0 and 1 or -1
    r(0,edge,248,1,ink);r(1,edge+dir,246,1,0xa15c36)
    r(2,edge+2*dir,244,1,0x57312b)
    r(3,edge+3*dir,242,1,i==0 and 0x22526a or 0x0b1b2b)
    for _,x in ipairs({3,244})do bolt(x,edge+3*dir)end
  end
end
plane("Рубрики")
for _,i in ipairs({8,10}) do
  oy=i*18
  r(4,5,240,9,0x1d4a56)
  for _,x in ipairs({16,231}) do star(x,9,0xd3984b) end
  r(23,9,35,1,0x347179);r(189,9,35,1,0x347179)
end
finish("atlas_index")
