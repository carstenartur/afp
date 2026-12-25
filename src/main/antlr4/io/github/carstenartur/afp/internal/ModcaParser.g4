parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, OTHER }

// Initial structural subset, not a complete MO:DCA conformance grammar.
stream : document* EOF ;
document : BDT (page | OTHER)* EDT ;
page : BPG OTHER* EPG ;
