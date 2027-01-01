#!MI-PLC 2
#@language c
#@name Brick furnace preheat
#include <miplcstd.h>
MI_SCAN(2);

/* A lever beside the PLC enables the furnace labelled kiln.
   The scan drives the heater directly. Stop before disconnecting the cable. */
static bool firing;

void scan(void) {
    bool enabled = mi_read_bool("redstone") && mi_valid("kiln.TEMPERATURE");
    int c = enabled ? mi_read_i32("kiln.TEMPERATURE") : 0;
    if (!enabled || c >= 1150) firing = false;
    else if (c < 1120) firing = true;
    mi_write_i32("kiln.HEAT", firing ? 100 : 0);
    mi_write_i32("kiln.QUOTA", enabled && c >= 1100 ? -1 : 0);
    mi_write_bool("kiln.RUN", enabled);
}
