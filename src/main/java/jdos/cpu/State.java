package jdos.cpu;

class State {
    int s_opcode_index;
    int s_cseip;
    int s_prefixes;
    boolean EA16;
    int s_base_ds;
    int s_base_ss;
    int s_base_val_ds;
    boolean rep_zero;
}