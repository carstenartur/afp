parser grammar ModcaParser;

tokens { BDT, EDT, BPG, EPG, BNG, ENG, BCP, CPD, CPC, CPI, ECP, BRG, ERG, BRS, ERS, BFN, FND, FNC, FNM, FNO, FNP, FNI, FNN, FNG, EFN, BCF, CFC, CFI, ECF, BAG, EAG, BPT, EPT, BIM, EIM, BOG, EOG, PTX, IPD, IOB, PGD, PTD, MCF, MDR, BOC, OCD, EOC, OBD, OBP, MIO, IDD, OTHER, BFM, EFM, BDG, EDG, BFG, EFG, FGD, BMM, IMM, EMM, MDD, MCC, MMC, PGP, BMO, EMO, MPO, IPO, BBC, EBC, MBC, BDD, BDA, BPS, EPS, IPS, MPS, BGR, EGR, GDD, GAD, MGO, NOP,
         MFC, TLE, IID, CDD, PTD1, IOC, CTC, PEC, PMC, BII, BPF, BDI, BSG, EII, EPF, EDI,
         ESG, MMT, MCD, MPT, MPG, MMD, MSU, ICP, PPO, IPG, MCF1, MMO, PFC, IEL, LLE, IRD }

// Structural profile. Keep NOP visible to listeners even between required fields.
singleImage : image EOF ;
library : (formMap | resourceGroup | resource | segment | overlay | codePage | fontSet | codedFont)+ EOF ;
// AFPC-0004-10, ch. 4. Keep unwrapped resource-only streams readable.
stream : (BPF gap (resourceGroup gap)* ((documentIndex gap)? document gap)* EPF
         | resourceGroup* (documentIndex | document)*) EOF ;
documentIndex : BDI (IEL | TLE | LLE | NOP)* EDI ;
// Indexed readers have already validated the enclosing document.
singlePage : page EOF ;
document : BDT (page | pageGroup | IMM | NOP | extension | container | mediumMap | environmentGroup)* EDT ;
environmentGroup : BDG (PGP | MDD | NOP | extension)* EDG ;
container : BOC gap (OCD gap)+ EOC ;
pageGroup : BNG (page | pageGroup | IMM | NOP | extension)* ENG ;
// AFPC-0004-10, p. 299. An NOP may occur within any begin/end domain.
gap : NOP* ;
page : BPG gap (activeEnvironment gap)? ((image | graphics | IPS | text | IOB | IPO | barcode | extension) gap)* EPG ;
activeEnvironment : BAG (PGD | PTD | MCF | MDR | MPO | MPS | NOP | extension)* EAG ;
text : BPT (PTX | NOP)* EPT ;
image : BIM gap (objectEnvironment gap)? (IPD gap)* EIM ;
objectEnvironment : BOG (OBD | OBP | MIO | IDD | NOP)* EOG ;
resourceGroup : BRG (resource | NOP)* ERG ;
resource : BRS gap (formMap | overlay | segment | BPS EPS | image | codePage | fontSet | codedFont
                   | container) gap ERS ;
fontSet : BFN gap FND gap FNC gap (FNM gap)? FNO gap FNP gap (FNI gap)+ (FNN gap)* (FNG gap)+ EFN ;
codedFont : BCF gap CFC gap CFI gap ECF ;
codePage : BCP gap CPD gap CPC gap (CPI gap)+ ECP ;

// The bare fields entry point has no enclosing BCP/ECP.
codePageFields : CPC CPI+ EOF ;
codePageResource : codePage EOF ;

formMap : BFM gap (BDG gap PGP gap MDD gap EDG gap)?
          (mediumMap gap)+ EFM ;
mediumMap : BMM gap (mediumControls | BFG gap (FGD gap)? mediumControls EFG gap) EMM ;
mediumControls : PGP gap MDD gap MCC gap (MMC gap)+ (mediumOption gap)* ;
overlay : BMO gap BAG gap ((MDR | MCF | MPS) gap)* PGD gap PTD gap EAG
          (text | graphics | IPS | image | IOB | barcode | NOP)* EMO ;
barcode : BBC gap BOG gap OBD gap OBP gap MBC gap BDD gap EOG gap BDA gap EBC ;
segment : BPS (graphics | image | barcode | NOP | extension)+ EPS ;
graphics : BGR gap (BOG gap OBD gap OBP gap (MGO gap)? GDD gap EOG | OBD gap OBP gap GDD)
           gap (GAD gap)+ EGR ;

// These identifiers used to be OTHER. Recognition must not narrow the
// existing extension points. The optional profile checks their scope.
extension : OTHER | TLE | LLE | BPF | EPF | BDI | EDI | IEL | BSG | ESG
          | mediumOption | legacyImageField | IPG | CDD | MCD | MPT | MPG | PPO
          | PTD1 | MCF1 | CTC | PEC | PMC | PFC ;
mediumOption : MFC | MMT | MMD | MSU | MMO ;
legacyImageField : BII | EII | IID | IOC | ICP | IRD ;
