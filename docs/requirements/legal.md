# Legal Requirements

Status: Draft
Last updated: 2026-12-21

The key words MUST, SHOULD and MAY are used as in RFC 2119.

> This document lists the legal consequences of running fk-brunnen at
> Försäkringskassan, as the engineering team understands them. It is not a
> legal opinion. Before it is relied on, it MUST be reviewed by
> Försäkringskassan's legal function and the data protection officer
> (*dataskyddsombudet*). References to statutes should be checked against the
> current consolidated text in SFS / Lagrummet.

## 1. Overview

Försäkringskassan is a Swedish government agency (*förvaltningsmyndighet*)
that administers the social insurance system and pays out benefits. That
changes the legal picture compared with a private company in four main ways:

1. **Personal data is regulated by registry law, not only by GDPR.** The
   social insurance registry rules in *socialförsäkringsbalken* (SFB)
   114 kap. decide what may be stored, for what purpose, and who may access
   it. GDPR and *dataskyddslagen* apply on top of that (database.md 2.2).
2. **Everything stored can be an official document** (*allmän handling*)
   that the public has a right to request, subject to secrecy rules.
3. **Data may not simply be deleted.** As an authority, Försäkringskassan
   must archive official documents and may destroy them only with legal
   support (*gallring*). This often overrides GDPR erasure.
4. **Security, procurement and accessibility rules for the public sector
   apply**, including protective security, NIS2 and public procurement.

| Area | Main sources | Section |
|------|--------------|---------|
| Social insurance registry law | SFB 114 kap.; förordning (2003:766) | 2 |
| Data protection | GDPR; dataskyddslagen (2018:218) | 3 |
| Public access and secrecy | Tryckfrihetsförordningen 2 kap.; OSL (2009:400) | 4 |
| Archiving | Arkivlagen (1990:782); arkivförordningen; RA-FS | 5 |
| Administrative procedure and automated decisions | Förvaltningslagen (2017:900); GDPR art. 22; AI Act | 6 |
| Security | Säkerhetsskyddslagen (2018:585); cybersäkerhetslagen (NIS2); MCF regulations | 7 |
| Outsourcing and cloud | OSL; säkerhetsskyddslagen; GDPR ch. V | 8 |
| Data sharing | SFB 110 & 114 kap.; OSL 10 kap.; Interoperable Europe Act | 9 |
| Signatures and payments | eIDAS; state payment rules | 10 |
| Procurement and licences | LOU (2016:1145); open-source licences | 11 |
| Accessibility and language | DOS-lagen (2018:1937); språklagen (2009:600) | 12 |

## 2. Social insurance registry law (SFB 114 kap.)

The processing of personal data in the social insurance administration is
governed by *socialförsäkringsbalken* (2010:110) 114 kap., with further rules
in *förordning (2003:766) om behandling av personuppgifter inom
socialförsäkringens administration*. These rules are *lex specialis*: where
they say something different from GDPR or dataskyddslagen, they take
precedence, within what GDPR allows member states to regulate.

- **LG-REG-01** Every data type that fk-brunnen stores MUST be mapped to a
  permitted purpose (*ändamål*) in SFB 114 kap. Data MUST NOT be stored or
  processed for a purpose the chapter does not permit, even if the data is
  already in the platform. This extends DB-DP-02.
- **LG-REG-02** SFB 114 kap. restricts which data may be used as search keys
  (*sökbegrepp*), in particular sensitive personal data. Indexes in tier 1
  (DB-T1-25), the data-subject index (DB-DP-10) and graph queries in tier 3
  MUST be checked against these restrictions. The knowledge graph is in
  effect a very powerful search tool, and MUST NOT allow searches that the
  registry rules forbid.
- **LG-REG-03** Direct access (*direktåtkomst*) for parties outside
  Försäkringskassan MUST NOT be given unless law or ordinance permits it for
  that party and that data. This applies to satellites placed outside
  Försäkringskassan and to APIs offered to other organisations.
- **LG-REG-04** Retention and destruction (*gallring*) rules in the registry
  law MUST be implemented per data type (DB-T1-21, DB-DP-20), together with the
  archiving rules in section 5.
- **LG-REG-05** If fk-brunnen is intended to be, or to feed, a database that
  the registry law names (for example *socialförsäkringsdatabasen*), the rules
  for that database (content, access, logging) MUST be applied in full. Which
  role fk-brunnen has is open (LQ1).

## 3. Data protection (GDPR and dataskyddslagen)

database.md section 2.2 already holds the detailed GDPR requirements. Being an
authority adds the following.

- **LG-DP-01** The legal basis for processing MUST be GDPR art. 6.1 c (legal
  obligation) or 6.1 e (task in the public interest / exercise of official
  authority), grounded in Swedish law. Consent (art. 6.1 a) SHOULD NOT be used
  as a basis, because of the imbalance between an authority and an
  individual.
- **LG-DP-02** Special-category data (art. 9), for example health data in
  sickness and disability benefits, MAY be processed only with support in
  dataskyddslagen 3 kap. or SFB 114 kap. Access to it MUST be limited to staff
  who need it for a case (DB-DP-32).
- **LG-DP-03** The right to erasure (art. 17) does not apply when processing
  is needed for a legal obligation or for archiving in the public interest
  (art. 17.3 b and d). In practice official documents MUST NOT be erased on
  request unless a *gallring* decision allows it (section 5). DB-DP-12 MUST
  therefore distinguish between data Försäkringskassan is allowed to erase
  and data it must keep, and MUST record the reason when a request is refused.
- **LG-DP-04** Under dataskyddslagen 5 kap. and art. 23, the right of access
  (art. 15) can be restricted by secrecy rules. An access response
  (DB-DP-10) MUST be screened for secrecy (section 4) before it is sent.
- **LG-DP-05** People with protected personal data (*skyddade
  personuppgifter*: *sekretessmarkering*, *skyddad folkbokföring*, *fingerade
  personuppgifter*) MUST be marked, and the marking MUST follow the data into
  every tier, satellite, backup, the graph and any data shared out. Address
  and other location data for these people MUST NOT be shown or exported
  without a manual secrecy assessment.
- **LG-DP-06** The supervisory authority is *Integritetsskyddsmyndigheten*
  (IMY). Personal data breaches MUST be reported to IMY within 72 hours
  (art. 33). The platform MUST be able to tell, from logs (DB-DP-31), which
  data subjects were affected by a breach.

## 4. Public access to official documents and secrecy

### 4.1 Official documents (*allmänna handlingar*)

Under *tryckfrihetsförordningen* (TF) 2 kap., a document held by an authority
is official once it is received (*inkommen*) or drawn up (*upprättad*). A
database entry is a document (*upptagning*), and so is a compilation that can
be produced from the data with routine measures (*potentiell handling*).

- **LG-OFF-01** It MUST be assumed that the contents of all three tiers can be
  official documents, including tier 3, since a graph query result can be a
  compilation the public has the right to request.
- **LG-OFF-02** It MUST be possible to locate and produce official documents
  promptly (*skyndsamt*) when someone requests them, with the secrecy assessment
  in 4.2 done first. The data-subject search (DB-DP-10) SHOULD be reusable for
  this.
- **LG-OFF-03** The design MUST NOT make documents harder to request, for
  example by making compilations that are routine today require special
  programming later. Changes that affect what counts as a routine compilation
  SHOULD be reviewed with the legal function.
- **LG-OFF-04** Received and drawn-up documents MUST be registered (*diarieförda*)
  or kept so they are easy to find, as required by OSL 5 kap. If fk-brunnen
  receives documents directly (for example from another organisation), it
  MUST be decided which system registers them (LQ2).
- **LG-OFF-05** Working material (*arbetsmaterial*, drafts) that is not yet
  official MUST be distinguishable from final documents, so that it is known
  when a document becomes official.

### 4.2 Secrecy (*offentlighets- och sekretesslagen*)

Data about individuals in social insurance is protected by *offentlighets- och
sekretesslagen* (2009:400) 28 kap. 1 §, with a presumption of secrecy
(*omvänt skaderekvisit*). Breaching secrecy is a crime (*brottsbalken* 20 kap.
3 §).

- **LG-SEC-01** All personal data about benefit recipients MUST be treated as
  secret by default. Access control (DB-DP-32) MUST stop staff from seeing
  data they do not need for their work, and access MUST be logged (DB-DP-31).
- **LG-SEC-02** Data MUST NOT be disclosed to another authority, organisation
  or system unless a provision allows it (*sekretessbrytande bestämmelse*), for
  example a duty to provide information (*uppgiftsskyldighet*, OSL 10 kap.
  28 §). Each data flow out of the platform MUST record which provision it
  rests on.
- **LG-SEC-03** Every JSON-LD property SHOULD carry, in our vocabulary, which
  secrecy provision normally applies to it, so that disclosure decisions and
  exports can be supported by tooling. The decision itself stays with a
  person, unless an automated assessment is permitted (section 6).
- **LG-SEC-04** Secrecy MUST be maintained in test environments, logs, metrics,
  error messages and support tickets. Personal data MUST NOT appear in
  Prometheus metrics (DB-GEN-06) or in application logs outside the protected
  access log.

## 5. Archiving (*arkivlagen*)

As an authority, Försäkringskassan must keep and care for its archive under
*arkivlagen* (1990:782), *arkivförordningen* (1991:446) and the regulations of
*Riksarkivet* (RA-FS). Official documents may only be destroyed (*gallras*)
where a law, an ordinance or a decision by Riksarkivet allows it, and as set
out in Försäkringskassan's own information management plan
(*informationshanteringsplan*).

- **LG-ARK-01** Every data type MUST be mapped to the information management
  plan, with its retention period and whether it is to be preserved
  permanently or destroyed (*bevaras* or *gallras*).
- **LG-ARK-02** Automatic deletion (DB-DP-20, DB-T2-05) MUST NOT delete
  official documents unless a *gallring* decision covers them. Where GDPR
  storage limitation and archiving rules conflict, the archiving rules apply
  to official documents, and the conflict MUST be documented.
- **LG-ARK-03** Note that deleting data can itself be a *gallring*. This
  includes removing data from tier 1 after archiving it to tier 2 (DB-T1-20),
  deleting old versions of objects (DB-T2-03), and rebuilding the graph
  (DB-T3-02) if the graph contains anything that is not in tiers 1 or 2.
- **LG-ARK-04** Data to be preserved MUST be kept in formats and with metadata
  that meet Riksarkivet's regulations on electronic documents, and MUST be
  possible to deliver to Riksarkivet. Whether JSON-LD, the archived contexts
  (DB-T2-10) and the signatures (DB-T2-11) meet these requirements MUST be
  confirmed with Försäkringskassan's archivists (LQ3).
- **LG-ARK-05** Preserved documents MUST stay readable and authentic over
  their whole life. This supports, and may extend, DB-T1-47 (keys resolvable
  for as long as documents are kept).
- **LG-ARK-06** A *gallring* that has been carried out MUST be recorded
  (what, when, under which decision), without keeping the destroyed data.
  This can share a mechanism with the erasure record in DB-DP-13 / Q12.

## 6. Administrative procedure and automated decisions

- **LG-ADM-01** If fk-brunnen data is used in case handling, *förvaltningslagen*
  (2017:900) applies: information that the authority receives in a case and
  that matters for the decision MUST be documented (27 §), and the decision
  MUST be possible to explain with the facts it was based on (32 §). The
  signed, versioned documents (DB-T1-49) and graph lineage (DB-T3-03) SHOULD
  be designed so this can be shown.
- **LG-ADM-02** Decisions MAY be made automatically (förvaltningslagen 28 §),
  but GDPR art. 22 still applies. Any automated decision that uses fk-brunnen
  data MUST have a legal basis, MUST let the individual have it reviewed, and
  MUST be traceable to the exact data and data versions it used.
- **LG-ADM-03** Corrections (*rättelse*, 36 §) and changes on review
  (*omprövning*, 37–39 §§) MUST NOT overwrite the data the original decision
  was based on. This is met by DB-T1-49 (changes as new signed versions).
- **LG-ADM-04** If tier 3 or any other component is used by an AI system to
  assess eligibility for benefits, that system is high-risk under the AI Act,
  (EU) 2024/1689, Annex III point 5(a). As a public body deploying it,
  Försäkringskassan MUST then carry out a fundamental rights impact assessment
  (art. 27) and meet the deployer duties (art. 26), including logging, human
  oversight and data quality. The application date for these duties MUST be
  checked, since the EU has proposed postponing it (LQ4).
- **LG-ADM-05** Profiling or risk scoring of individuals (for example for
  control of incorrect payments) MUST have explicit legal support and MUST be
  covered by the DPIA (DB-DP-50).

## 7. Security

### 7.1 Protective security (*säkerhetsskydd*)

Försäkringskassan handles payments and data that are important to Sweden's
security, so parts of its operations are likely to be *säkerhetskänslig
verksamhet* under *säkerhetsskyddslagen* (2018:585) and
*säkerhetsskyddsförordningen* (2021:955).

- **LG-SS-01** A protective security analysis (*säkerhetsskyddsanalys*) MUST
  decide whether fk-brunnen, or any of its data, is part of security-sensitive
  operations or holds security-classified information, before production
  (LQ5).
- **LG-SS-02** If it is, then: staff with access MUST pass security vetting
  (*säkerhetsprövning*); procurement of operation, support or development
  MUST be a *säkerhetsskyddad upphandling* with a *säkerhetsskyddsavtal*; and
  outsourcing MUST go through the suitability assessment and consultation
  with the supervisory authority that the act requires.
- **LG-SS-03** Satellites (DB-T1-12) MUST be included in the analysis, since
  each one is a separate installation, possibly at another site, that holds
  production data and its own signing keys.

### 7.2 Information and cyber security

- **LG-CS-01** As a government agency, Försäkringskassan MUST follow the
  information security regulations for state agencies issued by
  *Myndigheten för civilt försvar* (formerly MSB, currently MSBFS 2020:6 and
  2020:7), including information classification, risk analysis and
  reporting of IT incidents.
- **LG-CS-02** Central government administration is in scope of NIS2,
  (EU) 2022/2555, implemented in Sweden by *cybersäkerhetslagen* (in force
  2026-01-15). fk-brunnen MUST meet Försäkringskassan's duties under it:
  risk management measures, supply chain security, and reporting of
  significant incidents (early warning within 24 hours).
- **LG-CS-03** Every data type MUST get an information classification
  (confidentiality, integrity, availability) under Försäkringskassan's
  classification model. The classification SHOULD be recorded in our
  vocabulary alongside the personal-data markings (DB-DP-01).
- **LG-CS-04** Försäkringskassan is subject to *förordning (2007:603) om
  intern styrning och kontroll*. Controls in this document SHOULD be
  documented so that internal audit can check them.

## 8. Outsourcing, cloud and data location

- **LG-OUT-01** Letting an external provider operate a tier, a satellite, a
  backup or the key management (DB-T1-46) can amount to disclosing secret
  data (*röjande*) under OSL, even if the provider has no reason to look at
  the data. Before any outsourcing, a legal assessment MUST be made of
  secrecy, protective security (7.1) and the risk of access under foreign law
  (for example the US CLOUD Act), in line with eSam's guidance.
- **LG-OUT-02** Providers subject to the jurisdiction of a third country
  SHOULD NOT host or operate components that hold secret personal data, even
  when the data centre is in the EU/EEA. This tightens DB-DP-40.
- **LG-OUT-03** The default deployment SHOULD be Försäkringskassan's own
  OpenShift platform, or a provider approved under LG-OUT-01.

## 9. Data sharing with other organisations

- **LG-SHR-01** Sharing data (DB-LD-07, DB-DP-41) MUST rest on all of the
  following: a purpose permitted by SFB 114 kap.; a legal basis for the
  recipient to receive it; a provision that breaks secrecy (LG-SEC-02); and,
  for direct access, explicit support in law (LG-REG-03).
- **LG-SHR-02** Data shared as linked data MUST NOT reveal more than intended
  through links. IRIs (DB-LD-02) MUST NOT contain personal identity numbers
  or other personal data, since IRIs end up in logs, URLs and other
  organisations' systems.
- **LG-SHR-03** Data that is open by law (for example published reference
  data and vocabularies) MAY be published under *lagen (2022:818) om den
  offentliga sektorns tillhandahållande av data* (the open data act).
  Personal data and secret data MUST NOT be published as open data.
- **LG-SHR-04** If fk-brunnen is used for public services that exchange data
  across EU borders, the Interoperable Europe Act, (EU) 2024/903, requires an
  interoperability assessment, and the Single Digital Gateway regulation,
  (EU) 2018/1724, may require evidence exchange through the once-only
  technical system. Whether this applies MUST be checked (LQ6).

## 10. Signatures and payments

This section updates DB-T1-51 and Q16.

- **LG-SIG-01** PSD2, (EU) 2015/2366, regulates payment service providers.
  Försäkringskassan paying out benefits as a public authority is not itself a
  payment service provider, so PSD2 is unlikely to apply directly. Payments
  are instead governed by the rules for state payments (ordinances and
  regulations from the government, Ekonomistyrningsverket and Riksgälden) and
  by the agreements with the payment banks. Which rules apply MUST be
  confirmed (LQ7).
- **LG-SIG-02** Decisions that Försäkringskassan signs electronically MAY use
  an electronic seal for the authority rather than a person's signature.
  Whether an advanced or qualified seal under eIDAS is needed MUST be decided
  per document type.
- **LG-SIG-03** Under eIDAS as amended by (EU) 2024/1183, public bodies must
  accept the European Digital Identity Wallet where they require strong
  identification of users. If signatures or identities from individuals are
  stored in fk-brunnen, the design SHOULD allow for wallet-based credentials.
- **LG-SIG-04** Signed documents that hold personal data and that must be kept
  under section 5 will not be erased on request (LG-DP-03). This settles most
  of Q17 for official documents; Q17 remains for data that is not an
  official document or whose retention has ended.

## 11. Procurement and licences

- **LG-PRC-01** Buying licences, support, hosting or consultancy (for example
  Neo4j Enterprise, RustFS support, HSMs, a timestamping service) MUST follow
  *lagen (2016:1145) om offentlig upphandling* (LOU), or an existing framework
  agreement.
- **LG-PRC-02** Licences of all components MUST be recorded and checked.
  Neo4j Community Edition is GPLv3; this is not a problem for internal use,
  but MUST be considered before distributing a modified build (Q5).
- **LG-PRC-03** This repository is published under the MIT licence with
  Försäkringskassan as copyright holder. Nothing that is secret or that
  affects security (internal hostnames, data examples from production,
  security-classified design details) MUST be committed to it.

## 12. Accessibility and language

- **LG-UI-01** Any GUI built (TS-UI-01) MUST meet *lagen (2018:1937) om
  tillgänglighet till digital offentlig service*, which means EN 301 549
  (WCAG 2.1 level AA), and MUST have an accessibility statement
  (*tillgänglighetsredogörelse*) if it is offered to the public. Internal
  tools SHOULD meet the same level, because of Försäkringskassan's duties as
  an employer.
- **LG-UI-02** Under *språklagen* (2009:600) the language of public
  authorities is Swedish, in plain language (*klarspråk*). GUIs, decisions and
  other texts for the public MUST be in Swedish. Our vocabulary SHOULD carry
  Swedish labels (`rdfs:label@sv`) for all terms; English labels MAY be added.
  Internal technical documentation, such as this file, MAY be in English.

## 13. Open questions

- **LQ1** Is fk-brunnen a new registry, part of an existing one (for example
  *socialförsäkringsdatabasen*), or only technical storage for other
  systems? This decides which rules in SFB 114 kap. apply.
- **LQ2** Which system registers documents that arrive in fk-brunnen
  (LG-OFF-04)?
- **LQ3** Do JSON-LD, archived contexts and Data Integrity proofs meet
  Riksarkivet's requirements for preserved electronic documents
  (LG-ARK-04)?
- **LQ4** Will tier 3 or any other component feed an AI system that assesses
  eligibility, and when do the AI Act high-risk duties apply (LG-ADM-04)?
- **LQ5** Is fk-brunnen part of security-sensitive operations, and does it
  hold security-classified information (LG-SS-01)?
- **LQ6** Will fk-brunnen take part in cross-border exchange under SDG or the
  Interoperable Europe Act (LG-SHR-04)?
- **LQ7** Which state payment rules apply, and does PSD2 apply at all
  (LG-SIG-01)? If not, DB-T1-51 and Q16 should be updated.
- **LQ8** Where may satellites be placed: only in Försäkringskassan's own
  premises, or also at other authorities or partners? This affects
  LG-REG-03, LG-SS-03 and LG-OUT-01.
