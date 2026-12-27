# White Mode — NeoForge 1.21.1

## ปุ่มในโหมดสีขาว (v2)
| ปุ่ม | ผล |
|---|---|
| คลิกซ้ายแล้วปล่อย | ยิงแทง 1000 (คูลดาว 0.7 วิ) |
| คลิกซ้ายค้าง 3 วิ แล้วปล่อย | แทงชาร์จ + เลเซอร์แดง 3000 (3 วิ) |
| คลิกขวาแล้วปล่อย | ฟันรัว 300 (0.2 วิ) |
| คลิกขวาค้าง หันหน้า แล้วปล่อย | ฟันกวาด 1000 (1 วิ) |
| Ctrl ค้าง + W A S D | พุ่งและเปลี่ยนทิศ |
| R ค้าง 5 วิ > คลิกซ้ายล็อกเป้า > ปล่อย R | สกิลใหญ่ (20 วิ) |
| Q แล้วปล่อย / Q ค้าง | ต่อย / จับหน้า |
| J | เลือกมิติ |

การป้องกันทำงานเอง (โล่ 3000, +200 ทุก 10 วิ)

## สร้างไฟล์ .jar ด้วย GitHub (ไม่ต้องลงโปรแกรม)
1. สมัคร/ล็อกอิน github.com แล้วกด + > New repository > ตั้งชื่อ > Create repository
2. แตก zip นี้ก่อน
3. ในหน้า repository กด "uploading an existing file" แล้วลาก **ของที่อยู่ข้างใน** โฟลเดอร์ whitemode ทั้งหมดขึ้นไป (build.gradle ต้องอยู่ชั้นนอกสุด) แล้วกด Commit changes
4. โฟลเดอร์ .github เป็นโฟลเดอร์ซ่อน ให้เช็กว่าขึ้นไปด้วยไหม ถ้าไม่มี กด Add file > Create new file ตั้งชื่อว่า
   `.github/workflows/build.yml` แล้ววางเนื้อหาจากไฟล์เดียวกันใน zip (หรือจาก BUILD_YML.txt) แล้ว Commit
5. ไปแท็บ Actions > build > รอจนเป็นติ๊กเขียว (ถ้าไม่เริ่มเอง กด Run workflow)
6. กดเข้าไปในรอบที่สำเร็จ เลื่อนลงไปที่ Artifacts ดาวน์โหลด whitemode-jar แล้วแตก zip จะได้ whitemode-2.0.0.jar
7. ใส่ไฟล์ .jar ในโฟลเดอร์ mods ของ Minecraft 1.21.1 ที่ลง NeoForge 21.1.x แล้ว (เล่นหลายคนต้องลงทั้งเซิร์ฟเวอร์และผู้เล่น)

ถ้าขึ้นกากบาทแดง: กดเข้าไปที่ขั้น `gradle build` ก๊อปบรรทัดที่มีคำว่า `error:` ส่งมาให้แก้

## ปรับค่าได้ที่ config/whitemode-common.toml
thrustRadius (15), chargedThrustRadius (30), slashRadius (5), craterDepth (30),
loadChunksForAttacks, maxBlocksPerTick, destroyBlocks, whiteModeSeconds
