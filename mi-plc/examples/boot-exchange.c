#!MI-PLC 2
#@language c
#@target bios
#@name Exchange analog samples before handoff
#include <miplcstd.h>

/* Both stations run the same image. Set X1 redstone to 0..7 on one and
 * 8..15 on the other. Each X0 network card sends one two-byte sample. */
void scan(void) {
    int sample = mi_bios_spi(1, MI_ADC_READ);
    if (sample < 0) { mi_bios_hold(20); return; }
    int address = sample < 2048 ? 1 : 2;
    if (mi_bios_spi(0, MI_NIC_ADDRESS | address) != address ||
        mi_bios_spi(0, MI_NIC_PEER | (3 - address)) != 3 - address) {
        mi_bios_hold(21);
        return;
    }
    mi_bios_spi(0, MI_NIC_PUSH | (sample >> 8));
    mi_bios_spi(0, MI_NIC_PUSH | (sample & 255));
    if (mi_bios_spi(0, MI_NIC_SEND) != 2) { mi_bios_hold(22); return; }
    for (int i = 0; i < 24; i++) {
        if (mi_bios_spi(0, MI_NIC_LENGTH) != 2) continue;
        int high = mi_bios_spi(0, MI_NIC_POP);
        int low = mi_bios_spi(0, MI_NIC_POP);
        if (high < 0 || high > 15 || low < 0) { mi_bios_hold(24); return; }
        volatile uint16_t *data = (volatile uint16_t *)0x10000;
        data[0] = (uint16_t)(high * 256 + low);
        data[1] = (uint16_t)sample;
        mi_bios_keep(0x10000, 4);
        return;
    }
    mi_bios_hold(23);
}
