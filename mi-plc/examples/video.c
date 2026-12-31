#!MI-PLC 2
#@target bios
#@language c
#@name Dual video calibration
#include <miplcstd.h>

/* X0 drives the north display, X1 the south. Use one or two video cards,
 * at least 1 MiB of SRAM and a tier III CPU. The east/west panel stays on
 * the built-in output. Changing its debug pin never overwrites these rows. */
#define NORTH 0x10010000
#define SOUTH 0x100d0000
/* Keep both page tables out of the low SRAM borrowed by the console.
 * 0x10000 and 0x11000 are the CPU's direct aliases, below the colour data. */
#define WINDOW_TABLE 0x10000
#define TABLE 0x11000

/* The stock console borrows up to 28,800 bytes ending at 0x100a4000
 * and may split its image across low and extended SRAM. Skip eight pages
 * in the writer and reader mappings to leave the high part intact. */
static void colour_pages(void) {
    for (int page = 0; page < 169; page++) {
        int addr = NORTH + page * MI_PAGE_SIZE;
        if (addr >= 0x1009c000) addr += 8 * MI_PAGE_SIZE;
        mi_reg_write(TABLE + 4 * page, addr + MI_PAGE_R + MI_PAGE_W);
    }
    mi_reg_write(MI_IOMMU_COPY, TABLE);
    mi_reg_write(MI_IOMMU_COPY + MI_PAGE_FIRST, NORTH);
    mi_reg_write(MI_IOMMU_COPY + MI_PAGE_COUNT, 169);
    mi_reg_write(MI_IOMMU_X0, TABLE);
    mi_reg_write(MI_IOMMU_X0 + MI_PAGE_FIRST, NORTH);
    mi_reg_write(MI_IOMMU_X0 + MI_PAGE_COUNT, 169);
}

static void repeat(int base, int stride) {
    for (int y = 1; y < 360; y++) {
        mi_reg_write(MI_DMA_SRC, base);
        mi_reg_write(MI_DMA_DST, base + y * stride);
        mi_reg_write(MI_DMA_DESC, stride);
        mi_reg_write(MI_DMA_GO, 1);
    }
}

static void select_head(int slot, int base, int mode) {
    mi_bios_spi(slot, MI_GFX_LO | (base & 4095));
    mi_bios_spi(slot, MI_GFX_MID | ((base >> 12) & 4095));
    mi_bios_spi(slot, MI_GFX_HI | ((base >> 24) & 255));
    if (mi_bios_spi(slot, MI_GFX_FLIP | mode) != mode)
        mi_bios_hold(31 + slot);
}

void scan(void) {
    if (mi_reg_read(MI_RAM_BYTES) < 1048576) { mi_bios_hold(30); return; }
    mi_reg_write(MI_BOARD_CONTROL, MI_RESIDENT);
    mi_reg_write(MI_CPU_HZ, mi_reg_read(MI_CPU_MAX));
    mi_reg_write(MI_MMU, WINDOW_TABLE);
    mi_reg_write(MI_MMU + MI_PAGE_FIRST, 0xa000);
    mi_reg_write(WINDOW_TABLE, NORTH + MI_PAGE_R + MI_PAGE_W);
    mi_reg_write(MI_MMU + MI_PAGE_COUNT, 1);
    volatile uint8_t *p = (volatile uint8_t *)0xa000;
    int x;
    for (x = 0; x < 640; x++) {
        p[x * 3] = 255 * (x < 214);
        p[x * 3 + 1] = 255 * (x >= 214 && x < 427);
        p[x * 3 + 2] = 255 * (x >= 427);
    }
    colour_pages();
    repeat(NORTH, 1920);
    mi_reg_write(MI_IOMMU_COPY + MI_PAGE_COUNT, 0);
    mi_reg_write(WINDOW_TABLE, SOUTH + MI_PAGE_R + MI_PAGE_W);
    for (x = 0; x < 80; x++) p[x] = 255 * ((x / 5) % 2);
    repeat(SOUTH, 80);
    if (mi_bios_spi(0, MI_SPI_ID) == MI_GFX_ID) select_head(0, NORTH, MI_GFX_GBR);
    if (mi_bios_spi(1, MI_SPI_ID) == MI_GFX_ID) select_head(1, SOUTH, MI_GFX_MONO);
    mi_print("VIDEO TEST\nNORTH   G B R\nSOUTH   MONO\n");
}
