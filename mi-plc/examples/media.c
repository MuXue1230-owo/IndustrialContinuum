#!MI-PLC 2
#@target bios
#@language c
#@name SPI sector test
#include <miplcstd.h>

/* Use a spare X0 card. Sector 7 gets the test pattern only if it was all zero.
 * TX and RX occupy scratch SRAM below 0x9400 during POST. Reserve both ranges. */
#define TX 0x9000
#define RX 0x9200
#define SECTOR 7

int burst(int words) {
    mi_reg_write(MI_DMA_SRC, TX);
    mi_reg_write(MI_DMA_DST, RX);
    mi_reg_write(MI_DMA_DESC, MI_DMA_X0_BURST | (words * 2));
    mi_reg_write(MI_DMA_GO, 1);
    /* Reset firmware resumes after the card replies. MAIN must check next scan. */
    return mi_reg_read(MI_DMA_GO) == MI_DMA_DONE;
}

int inspect(void) {
    volatile uint16_t *tx = (volatile uint16_t *)TX;
    volatile uint16_t *rx = (volatile uint16_t *)RX;
    tx[0] = MI_MEDIA_READ | SECTOR;
    for (int i = 0; i < 64; i++) tx[i + 1] = MI_MEDIA_WORD | i;
    if (!burst(65)) return -1;
    int blank = 1;
    int match = 1;
    for (int i = 0; i < 64; i++) {
        int word = rx[i + 1];
        if (word != 0) blank = 0;
        if (word != ((2 * i) | ((2 * i + 1) << 8))) match = 0;
    }
    if (blank) return 0;
    if (match) return 1;
    return -1;
}

void scan(void) {
    if (mi_bios_spi(0, MI_SPI_ID) != MI_MEDIA_ID) { mi_bios_hold(10); return; }
    if (mi_bios_spi(0, MI_MEDIA_CLOCK) < 0) { mi_bios_hold(11); return; }
    int state = inspect();
    if (state < 0) { mi_bios_hold(12); return; }
    if (!state) {
        volatile uint16_t *tx = (volatile uint16_t *)TX;
        tx[0] = MI_MEDIA_WRITE | SECTOR;
        for (int i = 0; i < 128; i++) tx[i + 1] = MI_MEDIA_BYTE | (i << 8) | i;
        tx[129] = MI_MEDIA_SEAL | SECTOR;
        if (!burst(130) || inspect() != 1) { mi_bios_hold(13); return; }
    }
    mi_print("MEDIA OK\n");
}
