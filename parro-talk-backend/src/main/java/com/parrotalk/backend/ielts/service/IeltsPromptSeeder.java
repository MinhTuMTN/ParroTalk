package com.parrotalk.backend.ielts.service;

import com.parrotalk.backend.constant.ielts.IeltsModule;
import com.parrotalk.backend.constant.ielts.IeltsPromptSource;
import com.parrotalk.backend.constant.ielts.IeltsQuestionType;
import com.parrotalk.backend.constant.ielts.IeltsTaskType;
import com.parrotalk.backend.entity.IeltsWritingPrompt;
import com.parrotalk.backend.repository.IeltsWritingPromptRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Idempotently seeds 15 curated IELTS Writing prompts covering all Task 1 Academic visual types,
 * Task 1 General Training letter types, and Task 2 essay question types.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "application.ielts-writing.seed-enabled", havingValue = "true", matchIfMissing = true)
public class IeltsPromptSeeder implements ApplicationRunner {

    private final IeltsWritingPromptRepository promptRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<IeltsWritingPrompt> seeds = buildCuratedPrompts();
        int inserted = 0;
        for (IeltsWritingPrompt seed : seeds) {
            if (promptRepository.findBySlug(seed.getSlug()).isEmpty()) {
                promptRepository.save(seed);
                inserted++;
            }
        }
        if (inserted > 0) {
            log.info("Seeded {} curated IELTS Writing prompts.", inserted);
        }
    }

    private List<IeltsWritingPrompt> buildCuratedPrompts() {
        return List.of(
                // 1. Academic Task 1 — Line Graph
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-line-internet-adoption")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.LINE_GRAPH)
                        .title("Household Internet Access in Four Countries (2000–2020)")
                        .topic("Technology & Society")
                        .promptText("The line graph below shows the percentage of households with high-speed internet access in four countries between 2000 and 2020. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "LINE_GRAPH",
                                  "title": "Households with High-Speed Internet Access (%)",
                                  "subtitle": "Four countries, 2000–2020",
                                  "xKey": "year",
                                  "yUnit": "%",
                                  "yDomain": [0, 100],
                                  "series": [
                                    {"key": "southKorea", "label": "South Korea", "color": "#1f7f54"},
                                    {"key": "finland", "label": "Finland", "color": "#3b8fc4"},
                                    {"key": "uk", "label": "United Kingdom", "color": "#e3a21a"},
                                    {"key": "brazil", "label": "Brazil", "color": "#8b63d1"}
                                  ],
                                  "data": [
                                    {"year": "2000", "southKorea": 42, "finland": 30, "uk": 24, "brazil": 8},
                                    {"year": "2005", "southKorea": 76, "finland": 58, "uk": 52, "brazil": 18},
                                    {"year": "2010", "southKorea": 91, "finland": 81, "uk": 73, "brazil": 34},
                                    {"year": "2015", "southKorea": 96, "finland": 90, "uk": 86, "brazil": 56},
                                    {"year": "2020", "southKorea": 98, "finland": 95, "uk": 93, "brazil": 74}
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "LINE_GRAPH",
                                  "title": "Households with High-Speed Internet Access (%)",
                                  "units": "% of households",
                                  "timePeriod": "2000 to 2020",
                                  "categories": ["South Korea", "Finland", "United Kingdom", "Brazil"],
                                  "keyNumbers": [
                                    {"label": "South Korea", "value": "42%", "unit": "%", "period": "2000"},
                                    {"label": "South Korea", "value": "98%", "unit": "%", "period": "2020"},
                                    {"label": "Finland", "value": "30%", "unit": "%", "period": "2000"},
                                    {"label": "Finland", "value": "95%", "unit": "%", "period": "2020"},
                                    {"label": "United Kingdom", "value": "24%", "unit": "%", "period": "2000"},
                                    {"label": "United Kingdom", "value": "93%", "unit": "%", "period": "2020"},
                                    {"label": "Brazil", "value": "8%", "unit": "%", "period": "2000"},
                                    {"label": "Brazil", "value": "74%", "unit": "%", "period": "2020"}
                                  ],
                                  "overviewTrends": [
                                    "All four countries experienced substantial upward growth in household internet access over the 20-year period.",
                                    "South Korea maintained the highest penetration throughout, while Brazil remained lowest despite showing the steepest relative growth after 2005."
                                  ],
                                  "keyFeatures": [
                                    "South Korea surged from 42% (2000) to 91% (2010) before plateauing near saturation at 98% (2020).",
                                    "Finland and the UK followed similar trajectories, reaching 95% and 93% respectively by 2020.",
                                    "Brazil rose more than ninefold from 8% in 2000 to 74% in 2020."
                                  ],
                                  "notableComparisons": [
                                    "The gap between South Korea and Brazil narrowed from 34 percentage points (2000) to 24 percentage points (2020)."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 7.5")
                        .build(),

                // 2. Academic Task 1 — Bar Chart
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-bar-renewable-energy")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.BAR_CHART)
                        .title("Renewable Electricity Share in Five Nations (2010 vs 2023)")
                        .topic("Environment & Energy")
                        .promptText("The bar chart below compares the proportion of total electricity generated from renewable sources in five countries in 2010 and 2023. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "BAR_CHART",
                                  "title": "Share of Electricity Generated from Renewable Sources (%)",
                                  "subtitle": "2010 vs 2023",
                                  "xKey": "country",
                                  "yUnit": "%",
                                  "yDomain": [0, 100],
                                  "series": [
                                    {"key": "y2010", "label": "2010", "color": "#3b8fc4"},
                                    {"key": "y2023", "label": "2023", "color": "#1f7f54"}
                                  ],
                                  "data": [
                                    {"country": "Norway", "y2010": 95, "y2023": 98},
                                    {"country": "Denmark", "y2010": 32, "y2023": 78},
                                    {"country": "Germany", "y2010": 17, "y2023": 52},
                                    {"country": "Vietnam", "y2010": 26, "y2023": 41},
                                    {"country": "Japan", "y2010": 10, "y2023": 23}
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "BAR_CHART",
                                  "title": "Share of Electricity Generated from Renewable Sources (%)",
                                  "units": "% of total electricity",
                                  "timePeriod": "2010 and 2023",
                                  "categories": ["Norway", "Denmark", "Germany", "Vietnam", "Japan"],
                                  "keyNumbers": [
                                    {"label": "Norway", "value": "95%", "unit": "%", "period": "2010"},
                                    {"label": "Norway", "value": "98%", "unit": "%", "period": "2023"},
                                    {"label": "Denmark", "value": "32%", "unit": "%", "period": "2010"},
                                    {"label": "Denmark", "value": "78%", "unit": "%", "period": "2023"},
                                    {"label": "Germany", "value": "17%", "unit": "%", "period": "2010"},
                                    {"label": "Germany", "value": "52%", "unit": "%", "period": "2023"},
                                    {"label": "Vietnam", "value": "26%", "unit": "%", "period": "2010"},
                                    {"label": "Vietnam", "value": "41%", "unit": "%", "period": "2023"},
                                    {"label": "Japan", "value": "10%", "unit": "%", "period": "2010"},
                                    {"label": "Japan", "value": "23%", "unit": "%", "period": "2023"}
                                  ],
                                  "overviewTrends": [
                                    "Every surveyed country increased its share of renewable electricity between 2010 and 2023.",
                                    "Norway remained by far the highest in both years, whereas Denmark recorded the largest absolute jump (+46 percentage points)."
                                  ],
                                  "keyFeatures": [
                                    "Denmark jumped from 32% to 78%, and Germany tripled its share from 17% to 52%.",
                                    "Japan consistently had the smallest proportion, though it more than doubled from 10% to 23%."
                                  ],
                                  "notableComparisons": [
                                    "In 2010 Vietnam (26%) surpassed Germany (17%), whereas by 2023 Germany (52%) overtook Vietnam (41%)."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 3. Academic Task 1 — Pie Chart
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-pie-household-expenditure")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.PIE_CHART)
                        .title("Average Household Spending Breakdown (1985 vs 2020)")
                        .topic("Economics & Lifestyle")
                        .promptText("The two pie charts below illustrate how average household expenditure in a European country was distributed across six categories in 1985 and 2020. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "PIE_CHART",
                                  "title": "Distribution of Average Household Expenditure (%)",
                                  "subtitle": "1985 vs 2020",
                                  "unit": "%",
                                  "charts": [
                                    {
                                      "title": "1985",
                                      "slices": [
                                        {"name": "Food & Groceries", "value": 34, "color": "#1f7f54"},
                                        {"name": "Housing & Utilities", "value": 24, "color": "#3b8fc4"},
                                        {"name": "Transport", "value": 15, "color": "#e3a21a"},
                                        {"name": "Clothing", "value": 12, "color": "#f0703f"},
                                        {"name": "Leisure & Culture", "value": 9, "color": "#8b63d1"},
                                        {"name": "Healthcare", "value": 6, "color": "#66756e"}
                                      ]
                                    },
                                    {
                                      "title": "2020",
                                      "slices": [
                                        {"name": "Food & Groceries", "value": 18, "color": "#1f7f54"},
                                        {"name": "Housing & Utilities", "value": 36, "color": "#3b8fc4"},
                                        {"name": "Transport", "value": 14, "color": "#e3a21a"},
                                        {"name": "Clothing", "value": 6, "color": "#f0703f"},
                                        {"name": "Leisure & Culture", "value": 15, "color": "#8b63d1"},
                                        {"name": "Healthcare", "value": 11, "color": "#66756e"}
                                      ]
                                    }
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "PIE_CHART",
                                  "title": "Average Household Expenditure Breakdown (%)",
                                  "units": "% of household spending",
                                  "timePeriod": "1985 and 2020",
                                  "categories": ["Food & Groceries", "Housing & Utilities", "Transport", "Clothing", "Leisure & Culture", "Healthcare"],
                                  "keyNumbers": [
                                    {"label": "Food & Groceries", "value": "34%", "unit": "%", "period": "1985"},
                                    {"label": "Food & Groceries", "value": "18%", "unit": "%", "period": "2020"},
                                    {"label": "Housing & Utilities", "value": "24%", "unit": "%", "period": "1985"},
                                    {"label": "Housing & Utilities", "value": "36%", "unit": "%", "period": "2020"},
                                    {"label": "Transport", "value": "15%", "unit": "%", "period": "1985"},
                                    {"label": "Transport", "value": "14%", "unit": "%", "period": "2020"},
                                    {"label": "Clothing", "value": "12%", "unit": "%", "period": "1985"},
                                    {"label": "Clothing", "value": "6%", "unit": "%", "period": "2020"},
                                    {"label": "Leisure & Culture", "value": "9%", "unit": "%", "period": "1985"},
                                    {"label": "Leisure & Culture", "value": "15%", "unit": "%", "period": "2020"},
                                    {"label": "Healthcare", "value": "6%", "unit": "%", "period": "1985"},
                                    {"label": "Healthcare", "value": "11%", "unit": "%", "period": "2020"}
                                  ],
                                  "overviewTrends": [
                                    "Housing & Utilities replaced Food & Groceries as the single largest household expense by 2020.",
                                    "Spending proportions on Leisure and Healthcare increased notably, whereas Food and Clothing shares halved or dropped steeply."
                                  ],
                                  "keyFeatures": [
                                    "Food & Groceries fell from 34% in 1985 to 18% in 2020, while Housing climbed from 24% to 36%.",
                                    "Clothing declined by half (12% to 6%), while Transport remained nearly unchanged (15% to 14%)."
                                  ],
                                  "notableComparisons": [
                                    "In 2020, Leisure (15%) and Healthcare (11%) together accounted for over a quarter (26%) of total budgets, up from just 15% in 1985."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 4. Academic Task 1 — Table
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-table-underground-railways")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.TABLE)
                        .title("Underground Railway Systems in Six Major Cities")
                        .topic("Urban Transport")
                        .promptText("The table below provides information about the underground railway systems in six major cities. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "TABLE",
                                  "title": "Underground Railway Systems in Six Cities",
                                  "subtitle": "Opening year, network length, and annual ridership",
                                  "headers": ["City", "Year Opened", "Kilometres of Route", "Passengers per Year (millions)"],
                                  "rows": [
                                    ["London", "1863", "394", "775"],
                                    ["Paris", "1900", "199", "1191"],
                                    ["Tokyo", "1927", "155", "1927"],
                                    ["Washington DC", "1976", "126", "144"],
                                    ["Kyoto", "1981", "11", "45"],
                                    ["Los Angeles", "2001", "28", "50"]
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "TABLE",
                                  "title": "Underground Railway Systems in Six Cities",
                                  "units": "Year, km, millions of passengers/year",
                                  "timePeriod": "1863 to 2001 opening dates",
                                  "categories": ["London", "Paris", "Tokyo", "Washington DC", "Kyoto", "Los Angeles"],
                                  "keyNumbers": [
                                    {"label": "London", "value": "1863 / 394 km / 775m", "unit": "km, millions", "period": "1863"},
                                    {"label": "Paris", "value": "1900 / 199 km / 1191m", "unit": "km, millions", "period": "1900"},
                                    {"label": "Tokyo", "value": "1927 / 155 km / 1927m", "unit": "km, millions", "period": "1927"},
                                    {"label": "Washington DC", "value": "1976 / 126 km / 144m", "unit": "km, millions", "period": "1976"},
                                    {"label": "Kyoto", "value": "1981 / 11 km / 45m", "unit": "km, millions", "period": "1981"},
                                    {"label": "Los Angeles", "value": "2001 / 28 km / 50m", "unit": "km, millions", "period": "2001"}
                                  ],
                                  "overviewTrends": [
                                    "Older underground networks (London, Paris, Tokyo) are substantially longer and carry far more passengers than the newer systems opened after 1975.",
                                    "London has the oldest and longest network, whereas Tokyo serves by far the largest annual passenger volume."
                                  ],
                                  "keyFeatures": [
                                    "London opened earliest (1863) with 394 km—nearly double Paris (199 km)—yet carries 775 million passengers compared to Tokyo's 1,927 million.",
                                    "Kyoto has both the shortest route (11 km) and lowest ridership (45 million), just behind Los Angeles (28 km, 50 million)."
                                  ],
                                  "notableComparisons": [
                                    "Despite having less than half of London's route length (155 km vs 394 km), Tokyo transports nearly 2.5 times as many annual riders."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 5. Academic Task 1 — Process Diagram
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-process-plastic-recycling")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.PROCESS_DIAGRAM)
                        .title("Closed-Loop Plastic Bottle Recycling Process")
                        .topic("Environment & Industry")
                        .promptText("The diagram below illustrates the process by which used plastic bottles are collected and recycled into new products. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "PROCESS_DIAGRAM",
                                  "title": "Plastic Bottle Recycling Cycle",
                                  "subtitle": "7-stage closed-loop manufacturing process",
                                  "cyclical": true,
                                  "steps": [
                                    {"step": 1, "title": "Collection", "detail": "Consumers discard used plastic bottles into dedicated recycling bins."},
                                    {"step": 2, "title": "Transport", "detail": "Refuse trucks collect bins and transport bottles to a sorting facility."},
                                    {"step": 3, "title": "Sorting & Baling", "detail": "Bottles are sorted by colour/polymer type and compressed into dense bales."},
                                    {"step": 4, "title": "Shredding & Washing", "detail": "Bales are crushed into small plastic flakes, washed, and dried."},
                                    {"step": 5, "title": "Melting & Pelletizing", "detail": "Clean flakes are melted at high temperature and extruded into uniform pellets."},
                                    {"step": 6, "title": "Moulding", "detail": "Pellets are heated and moulded into new bottles, food trays, or textile fibres."},
                                    {"step": 7, "title": "Retail & Reuse", "detail": "Finished goods are distributed to shops, bought by consumers, and re-enter the cycle."}
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "PROCESS_DIAGRAM",
                                  "title": "Plastic Bottle Recycling Cycle",
                                  "units": "7 sequential stages (cyclical)",
                                  "timePeriod": "Continuous closed-loop cycle",
                                  "categories": ["Collection", "Transport", "Sorting & Baling", "Shredding & Washing", "Melting & Pelletizing", "Moulding", "Retail & Reuse"],
                                  "keyNumbers": [
                                    {"label": "Total stages", "value": "7", "unit": "stages", "period": "full cycle"}
                                  ],
                                  "overviewTrends": [
                                    "The diagram depicts a seven-stage cyclical process turning discarded plastic bottles into reusable consumer packaging and textiles.",
                                    "The workflow moves from consumer disposal and mechanical sorting to thermal reprocessing and retail redistribution."
                                  ],
                                  "keyFeatures": [
                                    "Begins with household bin collection and truck transport to a sorting plant.",
                                    "Sorted bottles are compressed into bales before being shredded into flakes, washed, and dried.",
                                    "Flakes are melted into raw plastic pellets, moulded into new bottles/containers, and sold to restart the loop."
                                  ],
                                  "notableComparisons": [
                                    "Requires predominantly passive-voice sequencing across physical (sorting, shredding) and thermal (melting, moulding) stages."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 6. Academic Task 1 — Map
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-map-harbourville-redevelopment")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.MAP)
                        .title("Redevelopment of Harbourville Coastal Town (1995 vs 2025)")
                        .topic("Urban Planning")
                        .promptText("The two maps below show the coastal town of Harbourville in 1995 and after redevelopment in 2025. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "MAP",
                                  "title": "Harbourville Coastal Town Redevelopment",
                                  "subtitle": "1995 vs 2025",
                                  "panels": [
                                    {
                                      "label": "Harbourville — 1995",
                                      "zones": [
                                        {"id": "woodland", "label": "Woodland Park", "x": 8, "y": 10, "w": 32, "h": 28, "kind": "nature"},
                                        {"id": "farmland", "label": "Farmland", "x": 54, "y": 10, "w": 38, "h": 28, "kind": "nature"},
                                        {"id": "cottages", "label": "Village Cottages", "x": 10, "y": 48, "w": 30, "h": 20, "kind": "residential"},
                                        {"id": "shops", "label": "Local Shops", "x": 46, "y": 48, "w": 22, "h": 20, "kind": "commercial"},
                                        {"id": "fish_market", "label": "Fish Market", "x": 74, "y": 48, "w": 18, "h": 20, "kind": "commercial"},
                                        {"id": "pier", "label": "Fishing Pier & Sea", "x": 8, "y": 76, "w": 84, "h": 18, "kind": "water"}
                                      ],
                                      "features": ["Two-lane Main Road (East–West)", "Small Fishing Boats"]
                                    },
                                    {
                                      "label": "Harbourville — 2025",
                                      "zones": [
                                        {"id": "woodland_small", "label": "Reduced Park", "x": 8, "y": 10, "w": 18, "h": 28, "kind": "nature"},
                                        {"id": "tech_hub", "label": "University & Tech Hub", "x": 30, "y": 10, "w": 26, "h": 28, "kind": "civic"},
                                        {"id": "apartments", "label": "Apartment Blocks", "x": 60, "y": 10, "w": 32, "h": 28, "kind": "residential"},
                                        {"id": "hotel", "label": "Seaside Hotel", "x": 10, "y": 48, "w": 28, "h": 20, "kind": "commercial"},
                                        {"id": "mall", "label": "Shopping Centre", "x": 44, "y": 48, "w": 24, "h": 20, "kind": "commercial"},
                                        {"id": "marina", "label": "Yacht Marina & Cafes", "x": 72, "y": 48, "w": 20, "h": 20, "kind": "water"},
                                        {"id": "promenade", "label": "Pedestrian Promenade & Sea", "x": 8, "y": 76, "w": 84, "h": 18, "kind": "water"}
                                      ],
                                      "features": ["Pedestrianized Waterfront", "New Ferry Terminal"]
                                    }
                                  ]
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "MAP",
                                  "title": "Harbourville Coastal Town Redevelopment (1995 vs 2025)",
                                  "units": "Spatial layout changes",
                                  "timePeriod": "1995 to 2025",
                                  "categories": ["North-West Woodland", "North-East Farmland", "Central Cottages/Shops", "East Fish Market", "South Coastline/Pier"],
                                  "keyNumbers": [
                                    {"label": "Before year", "value": "1995", "unit": "year", "period": "1995"},
                                    {"label": "After year", "value": "2025", "unit": "year", "period": "2025"}
                                  ],
                                  "overviewTrends": [
                                    "Between 1995 and 2025, Harbourville transformed from a quiet fishing village with farmland and woodland into a modernized coastal tourism and educational hub.",
                                    "Green areas in the north shrank substantially while residential density and commercial/leisure amenities expanded."
                                  ],
                                  "keyFeatures": [
                                    "North-east farmland was completely replaced by apartment blocks; north-west woodland was halved to make room for a University & Tech Hub.",
                                    "Village cottages and local shops in the centre were replaced by a seaside hotel and shopping centre.",
                                    "The eastern fish market was converted into a yacht marina & cafes, and the south fishing pier became a pedestrian promenade with a ferry terminal."
                                  ],
                                  "notableComparisons": [
                                    "No farmland or traditional fishing market remained by 2025; only a smaller park section of the 1995 woodland survived."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 7. Academic Task 1 — Mixed Charts
                IeltsWritingPrompt.builder()
                        .slug("acad-t1-mixed-water-consumption")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.MIXED_CHARTS)
                        .title("Global Water Usage by Sector & Domestic Per-Capita Consumption")
                        .topic("Environment & Resources")
                        .promptText("The pie chart below shows global freshwater usage by sector, while the bar chart compares average daily domestic water consumption per person in four regions. Summarise the information by selecting and reporting the main features, and make comparisons where relevant.")
                        .chartConfigJson("""
                                {
                                  "visualType": "MIXED_CHARTS",
                                  "title": "Global Freshwater Use & Regional Domestic Consumption",
                                  "subtitle": "Sector share (%) and daily litres per person",
                                  "pie": {
                                    "title": "Global Freshwater Use by Sector (%)",
                                    "unit": "%",
                                    "slices": [
                                      {"name": "Agriculture", "value": 70, "color": "#1f7f54"},
                                      {"name": "Industry", "value": 19, "color": "#3b8fc4"},
                                      {"name": "Domestic", "value": 11, "color": "#e3a21a"}
                                    ]
                                  },
                                  "bar": {
                                    "title": "Daily Domestic Use per Person (Litres)",
                                    "xKey": "region",
                                    "yUnit": "L/day",
                                    "yDomain": [0, 400],
                                    "series": [
                                      {"key": "litres", "label": "Litres / person / day", "color": "#3b8fc4"}
                                    ],
                                    "data": [
                                      {"region": "North America", "litres": 360},
                                      {"region": "Europe", "litres": 165},
                                      {"region": "Southeast Asia", "litres": 115},
                                      {"region": "Sub-Saharan Africa", "litres": 45}
                                    ]
                                  }
                                }
                                """)
                        .visualDataSpecJson("""
                                {
                                  "chartType": "MIXED_CHARTS",
                                  "title": "Global Freshwater Usage by Sector & Daily Domestic Water Consumption",
                                  "units": "% share and litres per person per day",
                                  "timePeriod": "Snapshot comparison",
                                  "categories": ["Agriculture", "Industry", "Domestic", "North America", "Europe", "Southeast Asia", "Sub-Saharan Africa"],
                                  "keyNumbers": [
                                    {"label": "Agriculture", "value": "70%", "unit": "%", "period": "global"},
                                    {"label": "Industry", "value": "19%", "unit": "%", "period": "global"},
                                    {"label": "Domestic", "value": "11%", "unit": "%", "period": "global"},
                                    {"label": "North America", "value": "360", "unit": "L/day", "period": "daily"},
                                    {"label": "Europe", "value": "165", "unit": "L/day", "period": "daily"},
                                    {"label": "Southeast Asia", "value": "115", "unit": "L/day", "period": "daily"},
                                    {"label": "Sub-Saharan Africa", "value": "45", "unit": "L/day", "period": "daily"}
                                  ],
                                  "overviewTrends": [
                                    "Agriculture dominates global freshwater withdrawal (70%), while domestic consumption represents the smallest share globally (11%).",
                                    "Per-capita domestic water use varies starkly across regions, with North America consuming eight times as much per person as Sub-Saharan Africa."
                                  ],
                                  "keyFeatures": [
                                    "Industry uses 19% of global water—nearly double the domestic share (11%).",
                                    "North Americans average 360 litres/day, over twice Europe's 165 litres and triple Southeast Asia's 115 litres."
                                  ],
                                  "notableComparisons": [
                                    "Sub-Saharan Africa records only 45 litres per person per day, starkly lower than every other region."
                                  ]
                                }
                                """)
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 8. General Training Task 1 — Formal Letter
                IeltsWritingPrompt.builder()
                        .slug("gt-t1-formal-park-facilities")
                        .module(IeltsModule.GENERAL_TRAINING)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.FORMAL_LETTER)
                        .title("Complaint & Improvement Letter to City Council About Local Park")
                        .topic("Community & Public Services")
                        .promptText("You recently visited a public park in your neighbourhood and noticed that several facilities are in poor condition. Write a letter to the local city council.")
                        .bulletPointsJson("[\"Describe the problems with the park facilities\",\"Explain how these issues affect local residents\",\"Suggest specific improvements the council should make\"]")
                        .expectedTone("FORMAL")
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 9. General Training Task 1 — Semi-Formal Letter
                IeltsWritingPrompt.builder()
                        .slug("gt-t1-semiformal-flexible-hours")
                        .module(IeltsModule.GENERAL_TRAINING)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.SEMI_FORMAL_LETTER)
                        .title("Request to Manager for Flexible Working Hours")
                        .topic("Workplace & Career")
                        .promptText("You have been working full-time at your company for two years and now wish to request a change to flexible working hours for personal reasons. Write a letter to your line manager.")
                        .bulletPointsJson("[\"Explain why you are requesting flexible working hours\",\"Describe the new schedule you are proposing\",\"Reassure your manager that your work performance will not suffer\"]")
                        .expectedTone("SEMI_FORMAL")
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 10. General Training Task 1 — Informal Letter
                IeltsWritingPrompt.builder()
                        .slug("gt-t1-informal-new-apartment")
                        .module(IeltsModule.GENERAL_TRAINING)
                        .taskType(IeltsTaskType.TASK_1)
                        .questionType(IeltsQuestionType.INFORMAL_LETTER)
                        .title("Inviting a Close Friend to Visit Your New Apartment")
                        .topic("Friends & Daily Life")
                        .promptText("You have recently moved into a new apartment in another city. Write a letter to a close friend inviting them to come and stay with you for a weekend.")
                        .bulletPointsJson("[\"Describe your new apartment and neighbourhood\",\"Explain why you think they would enjoy visiting\",\"Suggest dates and activities you could do together\"]")
                        .expectedTone("INFORMAL")
                        .minWords(150)
                        .recommendedMinutes(20)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 11. Task 2 — Opinion (Agree/Disagree)
                IeltsWritingPrompt.builder()
                        .slug("acad-t2-opinion-remote-work")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_2)
                        .questionType(IeltsQuestionType.OPINION)
                        .title("Remote Work & Employee Productivity vs Collaboration")
                        .topic("Work & Technology")
                        .promptText("Many companies now allow employees to work from home for part or all of the week. Some people believe this improves productivity and work-life balance, while others argue it harms team collaboration and company culture. To what extent do you agree or disagree that remote work brings more benefits than drawbacks?")
                        .minWords(250)
                        .recommendedMinutes(40)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 12. Task 2 — Discussion (Discuss both views + opinion)
                IeltsWritingPrompt.builder()
                        .slug("acad-t2-discussion-space-exploration")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_2)
                        .questionType(IeltsQuestionType.DISCUSSION)
                        .title("Government Spending on Space Exploration vs Terrestrial Problems")
                        .topic("Science & Government")
                        .promptText("Some people think governments should spend large sums of money on space exploration, whereas others believe this funding should be directed toward solving urgent problems on Earth such as healthcare and poverty. Discuss both views and give your own opinion.")
                        .minWords(250)
                        .recommendedMinutes(40)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 13. Task 2 — Advantages / Disadvantages
                IeltsWritingPrompt.builder()
                        .slug("acad-t2-advdis-ai-university")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_2)
                        .questionType(IeltsQuestionType.ADVANTAGES_DISADVANTAGES)
                        .title("AI Tools in University Education: Advantages & Disadvantages")
                        .topic("Education & AI")
                        .promptText("University students increasingly rely on artificial intelligence tools to research topics, organize arguments, and polish essays. Do the advantages of this trend outweigh the disadvantages?")
                        .minWords(250)
                        .recommendedMinutes(40)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.5 - 8.0")
                        .build(),

                // 14. Task 2 — Problem / Solution
                IeltsWritingPrompt.builder()
                        .slug("acad-t2-problem-urban-traffic")
                        .module(IeltsModule.ACADEMIC)
                        .taskType(IeltsTaskType.TASK_2)
                        .questionType(IeltsQuestionType.PROBLEM_SOLUTION)
                        .title("Urban Traffic Congestion & Air Pollution Solutions")
                        .topic("Cities & Environment")
                        .promptText("Traffic congestion and air pollution have become severe problems in many rapidly growing cities. What are the main causes of this issue, and what practical measures can governments and individuals take to address it?")
                        .minWords(250)
                        .recommendedMinutes(40)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build(),

                // 15. General Training Task 2 — Two-Part Question
                IeltsWritingPrompt.builder()
                        .slug("gt-t2-twopart-career-changes")
                        .module(IeltsModule.GENERAL_TRAINING)
                        .taskType(IeltsTaskType.TASK_2)
                        .questionType(IeltsQuestionType.TWO_PART_QUESTION)
                        .title("Changing Careers Mid-Life: Reasons & Impacts")
                        .topic("Work & Society")
                        .promptText("Nowadays, many people choose to change their careers several times during their working lives rather than staying in one profession until retirement. Why is this happening? Is this a positive or negative development for individuals and society?")
                        .minWords(250)
                        .recommendedMinutes(40)
                        .source(IeltsPromptSource.CURATED)
                        .isPublished(true)
                        .difficultyBand("6.0 - 7.5")
                        .build()
        );
    }
}
