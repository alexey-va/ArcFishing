-- ArcFishing · hand-pixelled reel controls. Coordinates are native GUI pixels.
local root="./"
local s, layer, img, ox, oy
local function start(w,h)
  s=Sprite(w,h,ColorMode.RGB)
  img=nil;layer=nil;ox=0;oy=0
end
local function flush()
  if img then s:newCel(layer,1,img,Point(0,0)) end
end
local function plane(name)
  flush()
  layer=s:newLayer();layer.name=name;img=Image(s.width,s.height,ColorMode.RGB)
  ox,oy=0,0
end
local function finish(name)
  flush();s:deleteLayer(s.layers[1])
  s:saveAs(root.."art/"..name..".aseprite")
  s:saveCopyAs(root.."resourcepack/assets/arc/textures/font/fishing/"..name..".png")
  print(name.." "..s.width.."×"..s.height.." layers="..#s.layers)
  s:close()
end
local function p(x,y,c)
  img:drawPixel(x+ox,y+oy,app.pixelColor.rgba((c>>16)&255,(c>>8)&255,c&255,255))
end
local function r(x,y,w,h,c)
  for j=y,y+h-1 do for i=x,x+w-1 do p(i,j,c) end end
end
local function cut(x,y,w,h,c)
  r(x+2,y,w-4,h,c);r(x+1,y+1,w-2,h-2,c);r(x,y+2,w,h-4,c)
end
local ink,brown,walnut,cedar,honey,gold,cream=0x100f1c,0x331e24,0x633123,0x994d2d,0xc9793c,0xf2b65a,0xffe19a
local sea,blue,teal,mint=0x0d1e2b,0x17384c,0x236071,0x75dfc8
local pale=0xfff6d5
local function board()
  cut(0,2,254,19,ink);cut(1,3,252,16,walnut);r(3,3,248,1,honey);r(6,4,242,1,cedar)
  r(4,17,246,1,0x492329);r(4,18,246,1,0x733c2a)
  for _,q in ipairs({{3,36},{180,26},{207,44}}) do
    local x,w=q[1],q[2]
    cut(x,4,w,14,0x421f23);cut(x+1,5,w-2,12,0x193942)
    r(x+3,5,w-6,1,0x31606a);r(x+3,16,w-6,1,sea)
  end
  for _,x in ipairs({37,178}) do
    r(x,2,5,18,brown);r(x+1,2,3,17,honey);r(x+1,3,2,13,gold);r(x+1,4,1,10,cream)
    for _,y in ipairs({5,15}) do r(x+1,y,3,3,walnut);r(x+1,y,2,2,honey);p(x+1,y,cream) end
  end
  -- Submerged track. 17 equal cells at x=42 + 8n.
  r(42,4,136,14,ink);r(42,5,136,12,sea);r(42,8,136,7,blue);r(42,14,136,2,0x1d485d)
  for i=0,16 do
    local x=42+8*i
    r(x+2,9+i%3,4,1,0x2b6573);r(x+3,15,2,2,teal)
    if i%4==0 then r(x+3,14,2,3,0x52a4a2) end
  end
  -- Hourglass with bright sand. Its number remains real, readable text.
  ox=ox-2
  r(6,5,10,12,ink);r(7,6,8,10,blue)
  for i=0,2 do
    r(7+i,7+i,8-2*i,1,0x83cccf);r(7+i,14-i,8-2*i,1,0x83cccf)
    r(8+i,7+i,6-2*i,1,i==0 and 0x327382 or gold)
    r(8+i,14-i,6-2*i,1,i==2 and blue or honey)
  end
  r(10,10,2,2,cream);r(9,13,4,1,cream)
  for _,y in ipairs({5,15}) do r(6,y,10,1,0xbd753b);r(7,y,7,1,gold);p(7,y,cream) end
  ox=ox+2
end
local function strike()
  -- Silver hook and cork on the brass badge.
  r(193,6,1,7,0xb3ded9);r(189,12,5,2,0x709aab);r(189,10,1,3,pale)
  r(190,12,3,1,pale);p(190,11,mint);p(193,13,blue)
  r(192,6,3,3,0xb3ded9);p(193,7,blue)
  r(196,7,2,3,0xe75037);r(196,10,2,2,cream)
end
local function zone(w)
  r(0,5,w,12,0x185d52);r(0,6,w,10,0x248869);r(0,8,w,5,0x42b379)
  for i=0,w-1,8 do r(i+3,14,2,2,0x9eeda8) end
  for _,x in ipairs({0,w-2}) do r(x,4,2,14,0x93f1a2);r(x,5,1,12,0xdefcb8) end
  r(0,4,w,1,0x85e89d);r(0,17,w,1,0x67c589)
  for _,x in ipairs({2,w-5}) do r(x,4,3,2,0xd7ffb8);r(x,16,3,2,0xb7f7a8) end
end
local function cork(ready,miss)
  local red=miss and 0x7d8f9c or 0xf04c35
  r(3,0,3,17,ink);r(4,1,1,14,cream)
  r(2,4,5,10,ink);r(1,5,7,8,ink);r(0,7,9,5,ink)
  r(3,4,3,1,red);r(2,5,5,2,red);r(1,7,7,2,red)
  r(2,6,2,2,miss and 0xb9c5cf or 0xffae5c);p(3,5,pale)
  r(1,9,7,2,pale);r(2,11,5,1,0x89ccd6);r(3,12,3,1,0x419099)
  r(3,14,3,2,ink);p(4,14,gold)
  r(1,18,7,1,ink);r(2,17,5,2,ink);r(3,16,3,1,ink)
  r(2,18,5,1,ready and 0xfbff92 or gold);r(3,17,3,1,cream);p(4,16,pale)
  if ready then r(0,3,2,1,pale);r(7,3,2,1,pale);p(1,2,gold);p(7,2,gold) end
end
local function rope(pull)
  -- Taut rope with two-pixel twists and a striped no-pull sector.
  r(42,8,136,6,0x211c28);r(42,9,136,3,pull and 0xc36a3f or 0x844831)
  for i=0,33 do
    local x=42+i*4
    for j=0,2 do r(x+j,9+j,2,1,pull and 0xffc565 or 0xd19255) end
    p(x,9,pull and cream or gold)
  end
  r(154,5,24,12,0x7d3036)
  for i=0,3 do
    for j=0,9 do local x=154+i*6+5-j//2;r(x-1,6+j,2,1,pull and 0xff9358 or 0xe85a49) end
  end
  for i=0,2 do r(157+i*8,7,2,5,ink);r(157+i*8,13,2,2,ink) end
  if pull then
    for _,x in ipairs({44,146}) do for j=0,3 do
      r(x+j,6+j,3,1,gold);r(x+j,12-j,3,1,gold)
    end end
  end
end
local function pressure(w)
  zone(w)
  for i=0,w-1,8 do
    r(i+2,7,4,8,0x125949);r(i+2,7,4,6,0x73d891)
    r(i+2,7,4,2,0xd7ffb8);r(i+2,9,1,4,0xa0f6a0)
  end
end
local function fish(x,y,right)
  local colors={k=0x102334,b=0x237894,t=0x40b9c2,a=0x8bf2de,w=0xfff6d5,o=0xe87533,g=0xffcb5e}
  local rows={
    "......kkk......",
    "k....koggkkk...",
    "kk..kkttttabkk.",
    "kokkttaaaawwawk",
    "kgotaatttwkwttk",
    "kgotttaaaaaawgk",
    "kokkbwwwwwggok.",
    "kk..kkkoookkk..",
    "k.....kggk.....",
    ".......kk......"
  }
  for j,row in ipairs(rows) do for i=1,#row do
    local c=colors[row:sub(i,i)]
    if c then p(x+(right and i-1 or 15-i),y+j-1,c) end
  end end
end
local function chase(w,right)
  zone(w)
  r(2,6,w-4,9,0x1e755e);r(3,12,w-6,3,0x2a946e)
  local x=w//2-8
  fish(x,4,right)
  local tip=right and x+17 or x-3
  p(tip,8,pale);p(tip+(right and 3 or -3),6,mint)
  r(right and x-6 or x+18,10,3,1,0x86deb7)
  r(right and x-8 or x+19,8,4,1,mint)
end
local function slider()
  r(0,5,9,12,ink);r(1,4,7,14,ink);r(2,3,5,16,ink)
  r(1,6,7,10,honey);r(2,5,5,12,gold);r(3,4,3,14,cream)
  r(2,7,5,8,walnut);r(3,7,3,6,0xe15d35);r(4,7,1,5,0xffcb69)
  r(3,14,3,1,pale);p(4,15,cream);r(1,6,7,1,pale)
end
local function cursor()
  for i=0,4 do r(4-i,11+i,1+2*i,3,ink) end
  r(2,17,5,4,ink);r(3,18,3,2,0xd5672e)
  for i=0,3 do r(4-i,12+i,1+2*i,1,i<2 and pale or gold) end
  r(2,16,5,1,0xff9f37);r(3,17,3,1,honey);p(4,19,pale)
end
local function surf()
  for i=0,5 do
    local x=44+i*22
    r(x,7,8,1,0x247086);r(x+6,6,6,1,0x30949c);r(x+10,7,4,1,0x358692)
    r(x+15,12,4,1,0x2a7481);p(x+1,11,mint)
  end
end
start(254,88)
plane("Рама, латунь, часы")
for i=0,3 do oy=i*22;board() end
plane("Снасти и вода")
strike();oy=22;rope(false);oy=44;rope(true);oy=66;surf()
finish("reel_board")
start(56,176)
plane("Окно подсечки")
for i=0,1 do oy=i*22;zone(40+16*i) end
plane("Рабочее натяжение")
for i=0,1 do oy=(i+2)*22;pressure(40+16*i) end
plane("Рыба и кильватер")
for i=0,3 do oy=(i+4)*22;chase(40+16*(i%2),i>=2) end
finish("reel_zones")
start(9,110)
plane("Поплавок")
for i=0,2 do oy=i*22;cork(i==1,i==2) end
plane("Ползунок и указатель")
oy=66;slider();oy=88;cursor()
finish("reel_markers")
start(15,30)
plane("Снасти")
ox=3;oy=-3;cork(false,false)
-- The first icon is isolated to its own 10px row.
for j=10,20 do for i=0,14 do img:drawPixel(i,j,0) end end
ox=0;oy=10
cut(1,0,12,10,ink);cut(2,1,10,8,honey);cut(3,1,8,7,cream);cut(4,2,6,6,walnut)
r(6,4,2,2,gold);r(7,5,6,2,gold);r(11,4,3,4,ink);r(12,5,1,2,mint);p(3,3,pale)
plane("Рыбка")
oy=20;fish(0,0,true)
finish("reel_icons")
